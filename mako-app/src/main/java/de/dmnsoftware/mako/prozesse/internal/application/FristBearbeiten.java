package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.mako.prozesse.api.FristAbgelaufen;
import de.dmnsoftware.mako.prozesse.api.FristLaeuftAb;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FristBearbeiten {

  private final Fristen fristen;
  private final Vorgaenge vorgaenge;
  private final Vorgangsfuehrung fuehrung;
  private final ApplicationEventPublisher ereignisse;

  FristBearbeiten(
      Fristen fristen,
      Vorgaenge vorgaenge,
      Vorgangsfuehrung fuehrung,
      ApplicationEventPublisher ereignisse) {
    this.fristen = fristen;
    this.vorgaenge = vorgaenge;
    this.fuehrung = fuehrung;
    this.ereignisse = ereignisse;
  }

  @Transactional
  public boolean bearbeite(UUID frist, Instant jetzt) {
    var zeile = fristen.sperren(frist);
    if (zeile.isEmpty()) {
      return false;
    }
    var gesperrt = zeile.get();
    var prozess = vorgaenge.laden(gesperrt.vorgang()).orElseThrow();
    var mandant = prozess.kopf().mandant();
    var art = de.dmnsoftware.mako.prozesse.api.Fristart.valueOf(gesperrt.art().name());
    boolean eigenePflicht = eigenePflicht(gesperrt.art());
    if (gesperrt.faelligUm().filter(jetzt::isAfter).isPresent()) {
      fuehrung.anwenden(
          prozess, ablauf(prozess, gesperrt.art()), Optional.empty(), Optional.empty(), jetzt);
      ereignisse.publishEvent(
          new FristAbgelaufen(
              UUID.randomUUID(),
              mandant,
              gesperrt.vorgang(),
              frist,
              art,
              gesperrt.faelligUm().get(),
              eigenePflicht));
      return true;
    }
    if (!gesperrt.erinnert() && gesperrt.erinnernUm().filter(jetzt::isAfter).isPresent()) {
      fristen.erinnert(frist);
      ereignisse.publishEvent(
          new FristLaeuftAb(
              UUID.randomUUID(),
              mandant,
              gesperrt.vorgang(),
              frist,
              art,
              gesperrt.faelligUm().orElseThrow(),
              eigenePflicht));
      return true;
    }
    return false;
  }

  private static boolean eigenePflicht(Fristart art) {
    return art == Fristart.VERSAND || art == Fristart.ANTWORT_LFA;
  }

  private static Object ablauf(Prozess prozess, Fristart art) {
    return switch (prozess) {
      case Prozess.Beginn _ ->
          switch (art) {
            case VERSAND -> new Lieferbeginnereignis.VersandfristAbgelaufen();
            case APERAK -> new Lieferbeginnereignis.AperakfristAbgelaufen();
            case ANTWORT_NB -> new Lieferbeginnereignis.AntwortfristAbgelaufen();
            case ANTWORT_LFA, BEENDIGUNG, SCHLUSSWERT ->
                throw new IllegalStateException("Frist " + art + " gehört nicht zum Lieferbeginn");
          };
      case Prozess.Ende _ ->
          switch (art) {
            case ANTWORT_LFA -> new Lieferendeereignis.AntwortfristAbgelaufen();
            case APERAK -> new Lieferendeereignis.AperakfristAbgelaufen();
            case BEENDIGUNG -> new Lieferendeereignis.BeendigungsfristAbgelaufen();
            case SCHLUSSWERT -> new Lieferendeereignis.SchlusswertfristAbgelaufen();
            case VERSAND, ANTWORT_NB ->
                throw new IllegalStateException("Frist " + art + " gehört nicht zum Lieferende");
          };
    };
  }
}
