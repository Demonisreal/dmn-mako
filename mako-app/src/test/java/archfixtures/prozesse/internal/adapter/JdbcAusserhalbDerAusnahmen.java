package archfixtures.prozesse.internal.adapter;

import org.springframework.jdbc.core.simple.JdbcClient;

public class JdbcAusserhalbDerAusnahmen {

  private final JdbcClient jdbc;

  public JdbcAusserhalbDerAusnahmen(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public long zaehlen() {
    return jdbc.sql("select 1").query(Long.class).single();
  }
}
