package de.dmnsoftware.mako;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assumptions.assumeThat;

import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@MakoIT
class RechteIT {

  private static final List<String> SCHEMAS =
      List.of(
          "transport", "edifact", "pruefung", "prozesse", "messwerte", "klaerfall", "ereignisse");

  private static final List<String> NUR_ANHAENGBAR =
      List.of("vorgang_schritt", "klaerfall_eintrag", "audit_log");

  private final JdbcClient app;
  private final JdbcClient migration = JdbcClient.create(TestUmgebung.migration());

  @Autowired
  RechteIT(JdbcClient app) {
    this.app = app;
  }

  @AfterEach
  void probetabelleWegraeumen() {
    migration.sql("drop table if exists transport.rechteprobe").update();
  }

  @Test
  void keineDerRollenIstSuperuserOderDarfRollenUndDatenbankenAnlegen() {
    var rollen =
        app.sql(
                """
                select rolname from pg_roles
                where rolname in ('mako_app', 'mako_migration')
                  and (rolsuper or rolcreaterole or rolcreatedb or rolbypassrls)
                """)
            .query(String.class)
            .list();

    assertThat(rollen).isEmpty();
  }

  @Test
  void datenbankUndSchemasGehoerenDerMigrationsrolle() {
    var eigentuemer =
        app.sql(
                """
                select pg_get_userbyid(datdba) from pg_database where datname = current_database()
                union all
                select pg_get_userbyid(nspowner) from pg_namespace where nspname = any(?)
                """)
            .param(SCHEMAS.toArray(String[]::new))
            .query(String.class)
            .list();

    assertThat(eigentuemer).hasSize(SCHEMAS.size() + 1).containsOnly("mako_migration");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "create schema fremd",
        "create table transport.fremd (id int)",
        "create index fremd on transport.eingang (id)",
        "alter table transport.eingang add column fremd int",
        "drop table transport.eingang",
        "truncate table transport.eingang",
        "set role mako_migration"
      })
  void appRolleDarfKeinDdlUndKeinTruncate(String anweisung) {
    assertThat(sqlState(anweisung)).isEqualTo("42501");
  }

  @Test
  void neueTabellenDerMigrationsrolleSindFuerDieAppLesbarUndBeschreibbar() {
    migration
        .sql("create table transport.rechteprobe (id int generated always as identity, text text)")
        .update();

    app.sql("insert into transport.rechteprobe (text) values ('a')").update();
    var geaendert = app.sql("update transport.rechteprobe set text = 'b'").update();
    var gelesen = app.sql("select text from transport.rechteprobe").query(String.class).single();
    var geloescht = app.sql("delete from transport.rechteprobe").update();

    assertThat(geaendert).isEqualTo(1);
    assertThat(gelesen).isEqualTo("b");
    assertThat(geloescht).isEqualTo(1);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "transport",
        "edifact",
        "pruefung",
        "prozesse",
        "messwerte",
        "klaerfall",
        "ereignisse"
      })
  void flywayHistorieIstFuerDieAppNurLesbar(String schema) {
    var tabelle = schema + ".flyway_schema_history";

    assertThat(app.sql("select count(*) from " + tabelle).query(Long.class).single()).isPositive();
    assertThat(sqlState("delete from " + tabelle)).isEqualTo("42501");
    assertThat(sqlState("update " + tabelle + " set success = false")).isEqualTo("42501");
    assertThat(sqlState("insert into " + tabelle + " select * from " + tabelle)).isEqualTo("42501");
  }

  @Test
  void anhaengbareTabellenKennenFuerDieAppKeinUpdateUndKeinDelete() {
    var vorhanden =
        app.sql(
                """
                select schemaname || '.' || tablename from pg_tables where tablename = any(?)
                """)
            .param(NUR_ANHAENGBAR.toArray(String[]::new))
            .query(String.class)
            .list();
    assumeThat(vorhanden).isNotEmpty();

    for (var tabelle : vorhanden) {
      var spalte =
          app.sql(
                  """
                  select attname from pg_attribute
                  where attrelid = ?::regclass and attnum > 0 and not attisdropped
                  order by attnum limit 1
                  """)
              .param(tabelle)
              .query(String.class)
              .single();

      assertThat(sqlState("update " + tabelle + " set " + spalte + " = " + spalte))
          .isEqualTo("42501");
      assertThat(sqlState("delete from " + tabelle)).isEqualTo("42501");
    }
  }

  @Test
  void auditLogSchreibtNurDerTriggerNichtDieApp() {
    assertThat(
            sqlState(
                """
                insert into klaerfall.audit_log (id, mandant_id, tabelle, schluessel, aktion, wer, inhalt)
                values (1, '9900000000011', 'klaerfall', 'x', 'INSERT', 'jemand', '{}')
                """))
        .isEqualTo("42501");

    app.sql(
            """
            insert into klaerfall.klaerfall
              (id, mandant_id, ursache, prioritaet, bezug_art, bezug_id, frist_um, quelle_ereignis,
               angelegt_um)
            values (gen_random_uuid(), '9900000000011', 'SYNTAXFEHLER', 'NORMAL', 'INTERCHANGE',
                    gen_random_uuid(), now(), gen_random_uuid(), now())
            """)
        .update();

    assertThat(
            app.sql("select tabelle || ' ' || aktion from klaerfall.audit_log")
                .query(String.class)
                .list())
        .containsExactly("klaerfall INSERT");
  }

  private String sqlState(String anweisung) {
    var state = new String[1];
    assertThatThrownBy(() -> app.sql(anweisung).update())
        .rootCause()
        .isInstanceOfSatisfying(SQLException.class, fehler -> state[0] = fehler.getSQLState());
    return state[0];
  }
}
