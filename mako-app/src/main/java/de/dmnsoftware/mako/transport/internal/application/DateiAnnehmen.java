package de.dmnsoftware.mako.transport.internal.application;

import de.dmnsoftware.mako.transport.api.DateiEmpfangen;
import de.dmnsoftware.mako.transport.internal.domain.Eingang;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DateiAnnehmen {

  private final Eingaenge eingaenge;
  private final Mandanten mandanten;
  private final ApplicationEventPublisher ereignisse;
  private final Clock uhr;

  DateiAnnehmen(
      Eingaenge eingaenge, Mandanten mandanten, ApplicationEventPublisher ereignisse, Clock uhr) {
    this.eingaenge = eingaenge;
    this.mandanten = mandanten;
    this.ereignisse = ereignisse;
    this.uhr = uhr;
  }

  @Transactional
  public Optional<UUID> annehmen(String mandant, byte[] inhalt, String quelle) {
    if (!mandanten.bekannt(mandant)) {
      throw new IllegalArgumentException("Mandant ist nicht konfiguriert");
    }
    var eingang = Eingang.aus(mandant, quelle, Instant.now(uhr), inhalt);
    if (!eingaenge.anlegen(eingang, inhalt)) {
      return Optional.empty();
    }
    ereignisse.publishEvent(
        new DateiEmpfangen(
            eingang.id(), mandant, eingang.empfangenUm(), eingang.groesse(), eingang.sha256()));
    return Optional.of(eingang.id());
  }
}
