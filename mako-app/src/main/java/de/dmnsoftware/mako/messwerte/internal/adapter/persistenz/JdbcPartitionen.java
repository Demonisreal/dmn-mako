package de.dmnsoftware.mako.messwerte.internal.adapter.persistenz;

import de.dmnsoftware.mako.messwerte.internal.application.Partitionen;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPartitionen implements Partitionen {

  private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("'messwert_'uuuu_MM");

  private final JdbcClient jdbc;

  JdbcPartitionen(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public int anlegen(LocalDate von, LocalDate bis) {
    return jdbc.sql("select messwerte.partitionen_anlegen(:von, :bis)")
        .param("von", von)
        .param("bis", bis)
        .query(Integer.class)
        .single();
  }

  @Override
  public Set<YearMonth> vorhanden() {
    return jdbc
        .sql(
            """
            select c.relname
            from pg_inherits i
            join pg_class c on c.oid = i.inhrelid
            where i.inhparent = 'messwerte.messwert'::regclass
            """)
        .query(String.class)
        .list()
        .stream()
        .map(name -> YearMonth.parse(name, NAME))
        .collect(Collectors.toUnmodifiableSet());
  }
}
