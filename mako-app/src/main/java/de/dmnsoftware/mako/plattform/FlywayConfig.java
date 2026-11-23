package de.dmnsoftware.mako.plattform;

import java.util.List;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.BeanRegistrar;
import org.springframework.beans.factory.BeanRegistry;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationInitializer;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
@Import(FlywayConfig.Schemas.class)
class FlywayConfig {

  static class Schemas implements BeanRegistrar {

    private static final List<String> SCHEMAS =
        List.of(
            "transport", "edifact", "pruefung", "prozesse", "messwerte", "klaerfall", "ereignisse");

    @Override
    public void register(BeanRegistry registry, Environment env) {
      for (String schema : SCHEMAS) {
        String flywayName = schema + "Flyway";
        registry.registerBean(
            flywayName, Flyway.class, spec -> spec.supplier(context -> fuerSchema(env, schema)));
        registry.registerBean(
            flywayName + "Initializer",
            FlywayMigrationInitializer.class,
            spec ->
                spec.supplier(context ->
                    new FlywayMigrationInitializer(context.bean(flywayName, Flyway.class))));
      }
    }

    private static Flyway fuerSchema(Environment env, String schema) {
      return Flyway.configure()
          .dataSource(
              env.getRequiredProperty("spring.datasource.url"),
              env.getRequiredProperty("mako.flyway.user"),
              env.getRequiredProperty("mako.flyway.password"))
          .schemas(schema)
          .createSchemas(true)
          .locations("classpath:db/migration/" + schema, "classpath:db/callback")
          .load();
    }
  }
}
