package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristenrechner;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Lieferanmeldungen {

  public static final class ZuFrueh extends RuntimeException {

    private final LocalDate fruehesterBeginn;

    ZuFrueh(LocalDate fruehesterBeginn) {
      super("Zuordnungsbeginn liegt vor dem frühesten Beginn");
      this.fruehesterBeginn = fruehesterBeginn;
    }

    public LocalDate fruehesterBeginn() {
      return fruehesterBeginn;
    }
  }

  public static final class Kalenderluecke extends RuntimeException {

    Kalenderluecke(Year jahr) {
      super("Werktagskalender fehlt für " + jahr);
    }
  }

  public static final class AndererInhalt extends RuntimeException {

    AndererInhalt() {
      super("Idempotency-Key wurde mit anderem Inhalt schon verwendet");
    }
  }

  private static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");
  private static final Duration AUFBEWAHRUNG = Duration.ofHours(24);

  private final ApiAnfragen anfragen;
  private final Anmeldestaende staende;
  private final LieferbeginnAnlegen anlegen;
  private final Fristenrechner rechner;
  private final Clock uhr;

  Lieferanmeldungen(
      ApiAnfragen anfragen,
      Anmeldestaende staende,
      LieferbeginnAnlegen anlegen,
      Fristenrechner rechner,
      Clock uhr) {
    this.anfragen = anfragen;
    this.staende = staende;
    this.anlegen = anlegen;
    this.rechner = rechner;
    this.uhr = uhr;
  }

  @Transactional
  public UUID annehmen(String schluessel, String fingerabdruck, Anmeldung anmeldung) {
    var frueher = anfragen.zumSchluessel(schluessel);
    if (frueher.isPresent()) {
      if (!frueher.get().fingerabdruck().equals(fingerabdruck)) {
        throw new AndererInhalt();
      }
      return frueher.get().vorgang();
    }
    var jetzt = Instant.now(uhr);
    switch (rechner.lieferbeginnFruehestens(LocalDate.ofInstant(jetzt, DEUTSCHE_ZEIT))) {
      case Fristergebnis.Faellig(var ab, _) -> {
        var fruehester = LocalDate.ofInstant(ab, DEUTSCHE_ZEIT);
        if (anmeldung.zuordnungsbeginn().isBefore(fruehester)) {
          throw new ZuFrueh(fruehester);
        }
      }
      case Fristergebnis.KalenderLuecke(var jahr) -> throw new Kalenderluecke(jahr);
    }
    var vorgang = anlegen.anlegen(anmeldung);
    anfragen.merken(schluessel, fingerabdruck, vorgang, jetzt);
    return vorgang;
  }

  @Transactional(readOnly = true)
  public Optional<Anmeldestand> stand(UUID vorgang) {
    return staende.zumVorgang(vorgang);
  }

  @Transactional
  public int aufraeumen() {
    return anfragen.aufraeumen(Instant.now(uhr).minus(AUFBEWAHRUNG));
  }
}
