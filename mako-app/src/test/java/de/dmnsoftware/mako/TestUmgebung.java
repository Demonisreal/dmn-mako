package de.dmnsoftware.mako;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

public final class TestUmgebung
    implements ApplicationContextInitializer<ConfigurableApplicationContext> {

  private static final String POSTGRES_IMAGE =
      "postgres:18.7-alpine3.24@sha256:0115267ab5a509022df9319c77be365cef335adb71556c75f60f5360ee247e71";

  private static final String APP_BENUTZER = "mako_app";
  private static final String APP_PASSWORT = "nur-test-mako-app";
  private static final String MIGRATION_BENUTZER = "mako_migration";
  private static final String MIGRATION_PASSWORT = "nur-test-mako-migration";
  private static final String DEADLOCK = "40P01";

  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(
              DockerImageName.parse(POSTGRES_IMAGE).asCompatibleSubstituteFor("postgres"))
          .withCopyFileToContainer(
              MountableFile.forHostPath(Path.of("../deploy/postgres/01-mako-app.sh")),
              "/docker-entrypoint-initdb.d/01-mako-app.sh")
          .withEnv("MAKO_DB_PASSWORD", APP_PASSWORT)
          .withEnv("MAKO_MIGRATION_PASSWORD", MIGRATION_PASSWORT)
          .withCreateContainerCmdModifier(
              cmd -> cmd.withName("mako-it-postgres-" + UUID.randomUUID()));

  private static final RSAKey TESTSCHLUESSEL;
  private static final HttpServer JWKS_SERVER;

  static {
    POSTGRES.start();
    try {
      TESTSCHLUESSEL = new RSAKeyGenerator(2048).keyID("mako-test").generate();
      JWKS_SERVER = starteJwksServer(new JWKSet(TESTSCHLUESSEL.toPublicJWK()));
    } catch (JOSEException | IOException e) {
      throw new ExceptionInInitializerError(e);
    }
  }

  @Override
  public void initialize(ConfigurableApplicationContext context) {
    var address = JWKS_SERVER.getAddress();
    TestPropertyValues.of(
            Map.of(
                "spring.datasource.url",
                POSTGRES.getJdbcUrl(),
                "spring.datasource.username",
                APP_BENUTZER,
                "spring.datasource.password",
                APP_PASSWORT,
                "mako.flyway.user",
                MIGRATION_BENUTZER,
                "mako.flyway.password",
                MIGRATION_PASSWORT,
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                "http://" + address.getHostString() + ":" + address.getPort() + "/certs"))
        .applyTo(context);
  }

  public static DataSource migration() {
    return new DriverManagerDataSource(
        POSTGRES.getJdbcUrl(), MIGRATION_BENUTZER, MIGRATION_PASSWORT);
  }

  static List<String> tabellen() {
    return JdbcClient.create(migration())
        .sql(
            """
            select format('%I.%I', schemaname, tablename)
            from pg_tables
            where schemaname not in ('pg_catalog', 'information_schema')
              and tablename <> 'flyway_schema_history'
            order by schemaname, tablename
            """)
        .query(String.class)
        .list();
  }

  public static void leeren() {
    var jdbc = JdbcClient.create(migration());
    var tabellen = String.join(", ", tabellen());
    for (int versuch = 0; ; versuch++) {
      try {
        jdbc.sql("truncate table " + tabellen).update();
        return;
      } catch (DataAccessException e) {
        if (versuch == 3
            || !(e.getMostSpecificCause() instanceof SQLException fehler
                && DEADLOCK.equals(fehler.getSQLState()))) {
          throw e;
        }
        try {
          Thread.sleep(200);
        } catch (InterruptedException unterbrochen) {
          Thread.currentThread().interrupt();
          throw e;
        }
      }
    }
  }

  public static RSAKey testschluessel() {
    return TESTSCHLUESSEL;
  }

  private static HttpServer starteJwksServer(JWKSet jwks) throws IOException {
    byte[] json = jwks.toString().getBytes(UTF_8);
    var http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    http.createContext(
        "/certs",
        exchange -> {
          exchange.getResponseHeaders().add(HttpHeaders.CONTENT_TYPE, "application/json");
          exchange.sendResponseHeaders(200, json.length);
          try (var body = exchange.getResponseBody()) {
            body.write(json);
          }
        });
    http.start();
    return http;
  }
}
