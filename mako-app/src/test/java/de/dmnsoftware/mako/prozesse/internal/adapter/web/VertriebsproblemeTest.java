package de.dmnsoftware.mako.prozesse.internal.adapter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

class VertriebsproblemeTest {

  private final Vertriebsprobleme probleme = new Vertriebsprobleme();

  @Test
  void zweiterOffenerLieferbeginnIstEinKonflikt() {
    var problem = probleme.gleichzeitig(verletzt("ein_offener_lieferbeginn"));

    assertThat(problem.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
    assertThat(problem.getType()).isEqualTo(URI.create("/probleme/offene-anmeldung"));
  }

  @Test
  void andereVerletzungBleibtEinFehler() {
    var fehler = verletzt("ein_vorgang_je_schluessel");

    assertThatThrownBy(() -> probleme.gleichzeitig(fehler)).isSameAs(fehler);
  }

  private static DataIntegrityViolationException verletzt(String constraint) {
    return new DataIntegrityViolationException(
        "verletzt",
        new ConstraintViolationException(
            "duplicate key", new SQLException("duplicate key", "23505"), constraint));
  }
}
