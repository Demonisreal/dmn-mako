package de.dmnsoftware.mako.prozesse;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.TestUmgebung;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@Import(Prozessattrappen.class)
class PlattformImModultestIT {

  private static final List<String> SCHEMAS =
      List.of(
          "transport", "edifact", "pruefung", "prozesse", "messwerte", "klaerfall", "ereignisse");

  private final ConfigurableApplicationContext context;
  private final JdbcClient jdbc;

  @Autowired
  PlattformImModultestIT(ConfigurableApplicationContext context, JdbcClient jdbc) {
    this.context = context;
    this.jdbc = jdbc;
  }

  @Test
  void plattformLiefertDieSiebenFlywayInstanzen() {
    assertThat(context.getBeansOfType(Flyway.class))
        .containsOnlyKeys(SCHEMAS.stream().map(schema -> schema + "Flyway").toList());
  }

  @Test
  void plattformLiefertDieSecurityKonfiguration() {
    assertThat(context.getBeansOfType(SecurityFilterChain.class))
        .containsOnlyKeys("securityFilterChain");
  }

  @Test
  void jdbcStartetErstNachAllenMigrationen() {
    var dependsOn = context.getBeanFactory().getBeanDefinition("jdbcTemplate").getDependsOn();

    assertThat(dependsOn)
        .contains(
            SCHEMAS.stream().map(schema -> schema + "FlywayInitializer").toArray(String[]::new));
  }

  @Test
  void eventPublicationLiegtNurInEreignisse() {
    var tabellen =
        jdbc.sql(
                """
                select table_schema from information_schema.tables
                where table_name = 'event_publication'
                """)
            .query(String.class)
            .list();

    assertThat(tabellen).containsExactly("ereignisse");
  }
}
