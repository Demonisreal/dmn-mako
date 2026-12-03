package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.edifact.nachricht.Aperak;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.mako.edifact.api.Nachrichten;
import de.dmnsoftware.mako.prozesse.api.VorgangGestartet;
import de.dmnsoftware.mako.prozesse.api.Vorgangsart;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristenrechner;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsanfrage;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferende;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NachrichtVerarbeiten {

  private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

  private final Nachrichten nachrichten;
  private final Vorgaenge vorgaenge;
  private final Marktlokationen marktlokationen;
  private final Belieferungen belieferungen;
  private final Eingaenge eingaenge;
  private final Lieferendesuche lieferenden;
  private final Nachrichtenversand versand;
  private final Vorgangsfuehrung fuehrung;
  private final Fristenrechner rechner;
  private final ApplicationEventPublisher ereignisse;
  private final Clock uhr;

  NachrichtVerarbeiten(
      Nachrichten nachrichten,
      Vorgaenge vorgaenge,
      Marktlokationen marktlokationen,
      Belieferungen belieferungen,
      Eingaenge eingaenge,
      Lieferendesuche lieferenden,
      Nachrichtenversand versand,
      Vorgangsfuehrung fuehrung,
      Fristenrechner rechner,
      ApplicationEventPublisher ereignisse,
      Clock uhr) {
    this.nachrichten = nachrichten;
    this.vorgaenge = vorgaenge;
    this.marktlokationen = marktlokationen;
    this.belieferungen = belieferungen;
    this.eingaenge = eingaenge;
    this.lieferenden = lieferenden;
    this.versand = versand;
    this.fuehrung = fuehrung;
    this.rechner = rechner;
    this.ereignisse = ereignisse;
    this.uhr = uhr;
  }

  @Transactional
  public void verarbeiten(NachrichtGeprueft geprueft) {
    switch (geprueft.typ()) {
      case "UTILMD" -> utilmd(geprueft);
      case "APERAK" -> aperak(geprueft);
      default -> {}
    }
  }

  private void utilmd(NachrichtGeprueft geprueft) {
    var rohling = nachrichten.rohling(geprueft.mandant(), geprueft.nachricht());
    var utilmd = (Utilmd) new Nachrichtenleser().lesen(rohling);
    var absender = rohling.unb().komponente(1, 0);
    var jetzt = Instant.now(uhr);
    for (var vorfall : geprueft.verarbeitbar()) {
      var vorgang = utilmd.vorgaenge().get(vorfall.position() - 1);
      if (!vorfall.vorgangsnummer().map(vorgang.vorgangsnummer()::equals).orElse(true)) {
        throw new IllegalStateException(
            "Vorfall " + vorfall.position() + " passt nicht zur geprüften Nachricht");
      }
      switch (vorfall.pruefidentifikator()) {
        case "55002" ->
            antwort(
                    geprueft,
                    vorgang,
                    new Lieferbeginnereignis.Bestaetigt(datum(vorgang.beginn().orElseThrow())),
                    Optional.empty(),
                    jetzt)
                .ifPresent(marktlokation ->
                    vorgang
                        .messlokationen()
                        .forEach(melo -> marktlokationen.meloMerken(marktlokation, melo.id())));
        case "55003" ->
            antwort(
                geprueft,
                vorgang,
                new Lieferbeginnereignis.Abgelehnt(),
                vorgang.antworten().stream().map(Utilmd.Antwortstatus::code).findFirst(),
                jetzt);
        case "55036" ->
            antwort(
                geprueft,
                vorgang,
                new Lieferbeginnereignis.ExistierendeZuordnung(),
                Optional.empty(),
                jetzt);
        case "55010" -> beendigungsanfrage(geprueft, absender, vorgang, jetzt);
        case "55037" -> beendigung(geprueft, absender, vorgang, jetzt);
        default -> {}
      }
    }
  }

  private Optional<UUID> antwort(
      NachrichtGeprueft geprueft,
      Utilmd.Vorgang vorgang,
      Lieferbeginnereignis ereignis,
      Optional<String> code,
      Instant jetzt) {
    return vorgang
        .bezugsvorgang()
        .flatMap(eigener -> vorgaenge.zurReferenz(Referenzart.VORGANGSNUMMER_EIGEN, "", eigener))
        .filter(_ -> eingaenge.erstmals(geprueft.nachricht(), vorgang.vorgangsnummer(), jetzt))
        .flatMap(vorgaenge::laden)
        .filter(Prozess.Beginn.class::isInstance)
        .map(prozess -> {
          fuehrung.anwenden(prozess, ereignis, Optional.of(geprueft.nachricht()), code, jetzt);
          return prozess.kopf().marktlokation().id();
        });
  }

  private void beendigungsanfrage(
      NachrichtGeprueft geprueft, String partner, Utilmd.Vorgang vorgang, Instant jetzt) {
    if (vorgaenge
            .zurReferenz(Referenzart.VORGANGSNUMMER_PARTNER, partner, vorgang.vorgangsnummer())
            .isPresent()
        || !eingaenge.erstmals(geprueft.nachricht(), vorgang.vorgangsnummer(), jetzt)) {
      return;
    }
    var malo = vorgang.marktlokationen().getFirst().id();
    var marktlokation = marktlokationen.zurMalo(malo).orElseThrow();
    if (!marktlokation.netzbetreiber().equals(partner)) {
      throw new IllegalStateException(
          "55010 von " + partner + " für die Marktlokation eines anderen Netzbetreibers");
    }
    var zuordnungsbeginn = datum(vorgang.ende().or(vorgang::beginn).orElseThrow());
    var belieferung = belieferungen.am(marktlokation.id(), zuordnungsbeginn);
    var anfrage =
        new Beendigungsanfrage(
            geprueft.empfangenUm(),
            vorgang.uebertragungstagAnmeldung().orElseThrow(),
            zuordnungsbeginn,
            belieferung.flatMap(Belieferung::vertragsbindungBis),
            marktlokation.messtechnik());
    var eroeffnung = Lieferende.eroeffnen(anfrage, rechner);
    var id = UUID.randomUUID();
    var kopf =
        new Vorgangskopf(
            id,
            geprueft.mandant(),
            Vorgangsart.LIEFERENDE,
            marktlokation,
            partner,
            Vorgangsnummern.neu(id),
            jetzt,
            belieferung.map(Belieferung::kundennummer),
            belieferung.flatMap(Belieferung::vertragsbindungBis));
    var prozess = new Prozess.Ende(kopf, eroeffnung.vorgang());
    vorgaenge.anlegen(prozess, eroeffnung.aktionen(), jetzt);
    vorgaenge.verweisen(id, Referenzart.VORGANGSNUMMER_EIGEN, "", kopf.vorgangsnummer());
    vorgaenge.verweisen(id, Referenzart.VORGANGSNUMMER_PARTNER, partner, vorgang.vorgangsnummer());
    versand.beendigungsantwort(prozess, vorgang, jetzt);
    fuehrung.ausfuehren(prozess, eroeffnung.aktionen(), Optional.empty(), jetzt);
    ereignisse.publishEvent(
        new VorgangGestartet(
            UUID.randomUUID(),
            geprueft.mandant(),
            id,
            Vorgangsart.LIEFERENDE,
            malo,
            zuordnungsbeginn,
            jetzt));
  }

  private void beendigung(
      NachrichtGeprueft geprueft, String netzbetreiber, Utilmd.Vorgang vorgang, Instant jetzt) {
    var ende = vorgang.ende().or(vorgang::beginn).map(NachrichtVerarbeiten::datum).orElseThrow();
    vorgang.marktlokationen().stream()
        .findFirst()
        .flatMap(malo -> lieferenden.zuordenbar(geprueft.mandant(), malo.id(), netzbetreiber, ende))
        .filter(_ -> eingaenge.erstmals(geprueft.nachricht(), vorgang.vorgangsnummer(), jetzt))
        .flatMap(vorgaenge::laden)
        .ifPresent(prozess ->
            fuehrung.anwenden(
                prozess,
                new Lieferendeereignis.BeendigungEingegangen(ende),
                Optional.of(geprueft.nachricht()),
                Optional.empty(),
                jetzt));
  }

  private void aperak(NachrichtGeprueft geprueft) {
    var rohling = nachrichten.rohling(geprueft.mandant(), geprueft.nachricht());
    var aperak = (Aperak) new Nachrichtenleser().lesen(rohling);
    var jetzt = Instant.now(uhr);
    if (aperak.dokumentenname().equals("312")) {
      bezug(aperak.bezugVorgang(), aperak.bezugDokument())
          .ifPresent(vorgang ->
              quittung(
                  geprueft, vorgang, aperak.dokumentennummer(), true, Optional.empty(), jetzt));
      return;
    }
    Map<UUID, String> codes = new LinkedHashMap<>();
    for (var fehler : aperak.anwendungsfehler()) {
      bezug(fehler.vorgangsnummer(), Optional.of(fehler.dokumentennummer()))
          .ifPresent(vorgang -> codes.putIfAbsent(vorgang, fehler.fehlercode()));
    }
    codes.forEach((vorgang, code) ->
        quittung(geprueft, vorgang, aperak.dokumentennummer(), false, Optional.of(code), jetzt));
  }

  private Optional<UUID> bezug(Optional<String> vorgangsnummer, Optional<String> dokument) {
    return vorgangsnummer
        .flatMap(eigener -> vorgaenge.zurReferenz(Referenzart.VORGANGSNUMMER_EIGEN, "", eigener))
        .or(() ->
            dokument.flatMap(
                nummer -> vorgaenge.zurReferenz(Referenzart.DOKUMENTNUMMER, "", nummer)));
  }

  private void quittung(
      NachrichtGeprueft geprueft,
      UUID vorgang,
      String dokumentennummer,
      boolean anerkannt,
      Optional<String> code,
      Instant jetzt) {
    if (!eingaenge.erstmals(geprueft.nachricht(), dokumentennummer + "|" + vorgang, jetzt)) {
      return;
    }
    vorgaenge
        .laden(vorgang)
        .ifPresent(prozess -> {
          Object ereignis =
              switch (prozess) {
                case Prozess.Beginn _ ->
                    anerkannt
                        ? new Lieferbeginnereignis.Anerkannt()
                        : new Lieferbeginnereignis.Abgewiesen();
                case Prozess.Ende _ ->
                    anerkannt
                        ? new Lieferendeereignis.Anerkannt()
                        : new Lieferendeereignis.AntwortAbgewiesen();
              };
          fuehrung.anwenden(prozess, ereignis, Optional.of(geprueft.nachricht()), code, jetzt);
        });
  }

  private static LocalDate datum(Instant zeitpunkt) {
    return LocalDate.ofInstant(zeitpunkt, BERLIN);
  }
}
