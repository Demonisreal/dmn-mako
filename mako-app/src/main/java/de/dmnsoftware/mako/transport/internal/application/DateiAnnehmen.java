package de.dmnsoftware.mako.transport.internal.application;

import de.dmnsoftware.mako.transport.api.DateiAbgewiesen;
import de.dmnsoftware.mako.transport.api.DateiEmpfangen;
import de.dmnsoftware.mako.transport.api.Kanal;
import de.dmnsoftware.mako.transport.internal.domain.Eingang;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DateiAnnehmen {

  private static final Logger log = LoggerFactory.getLogger(DateiAnnehmen.class);

  private final Eingaenge eingaenge;
  private final Annahmeregeln regeln;
  private final ApplicationEventPublisher ereignisse;
  private final Clock uhr;

  DateiAnnehmen(
      Eingaenge eingaenge, Annahmeregeln regeln, ApplicationEventPublisher ereignisse, Clock uhr) {
    this.eingaenge = eingaenge;
    this.regeln = regeln;
    this.ereignisse = ereignisse;
    this.uhr = uhr;
  }

  @Transactional
  public Annahme annehmen(String mandant, byte[] inhalt, String quelle) {
    return annehmen(mandant, inhalt, quelle, Optional.empty());
  }

  @Transactional
  public Annahme annehmen(String mandant, byte[] inhalt, String quelle, Optional<Kanal> kanal) {
    pruefeMandant(mandant);
    if (inhalt.length > regeln.hoechstgroesse()) {
      log.warn(
          "Datei für Mandant {} abgelehnt: {} Bytes, höchstens {}",
          mandant,
          inhalt.length,
          regeln.hoechstgroesse());
      return new Annahme.ZuGross(inhalt.length, regeln.hoechstgroesse());
    }
    var eingang = Eingang.aus(mandant, quelle, Instant.now(uhr), inhalt);
    if (!eingaenge.anlegen(eingang, inhalt)) {
      return new Annahme.Doppelt();
    }
    ereignisse.publishEvent(
        new DateiEmpfangen(
            eingang.id(),
            mandant,
            eingang.empfangenUm(),
            eingang.groesse(),
            eingang.sha256(),
            kanal));
    return new Annahme.Angenommen(eingang.id());
  }

  @Transactional
  public void abweisen(String mandant, Kanal kanal, String quelle, long groesse) {
    pruefeMandant(mandant);
    var eingang = Eingang.zuGross(mandant, quelle, Instant.now(uhr), groesse);
    eingaenge.zuGrossAnlegen(eingang);
    log.warn(
        "Datei im Kanal {} für Mandant {} abgewiesen: {} Bytes, höchstens {}",
        kanal.name(),
        mandant,
        groesse,
        regeln.hoechstgroesse());
    ereignisse.publishEvent(
        new DateiAbgewiesen(
            UUID.randomUUID(),
            eingang.id(),
            mandant,
            kanal.name(),
            quelle,
            groesse,
            eingang.empfangenUm()));
  }

  private void pruefeMandant(String mandant) {
    if (!regeln.mandantBekannt(mandant)) {
      throw new IllegalArgumentException("Mandant ist nicht konfiguriert");
    }
  }
}
