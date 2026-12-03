package de.dmnsoftware.mako.pruefung.internal.application;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.Syntaxfehlercode;
import de.dmnsoftware.kalender.Werktagskalender;
import de.dmnsoftware.mako.edifact.api.AntwortdateiZumVersand;
import de.dmnsoftware.mako.edifact.api.ContrlZumVersand;
import de.dmnsoftware.mako.edifact.api.InterchangeAbgebrochen;
import de.dmnsoftware.mako.edifact.api.InterchangeGelesen;
import de.dmnsoftware.mako.edifact.api.InterchangeUnlesbar;
import de.dmnsoftware.mako.edifact.api.Nachrichten;
import de.dmnsoftware.mako.edifact.api.Syntaxbefund;
import de.dmnsoftware.mako.edifact.api.Umschlag;
import de.dmnsoftware.mako.edifact.api.Unb;
import de.dmnsoftware.mako.pruefung.api.Klaerungsgrund;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import de.dmnsoftware.mako.pruefung.api.PruefungFehlgeschlagen;
import de.dmnsoftware.mako.pruefung.api.VerarbeitbarerGeschaeftsvorfall;
import de.dmnsoftware.mako.pruefung.internal.domain.Antwortzeile;
import de.dmnsoftware.mako.pruefung.internal.domain.Pruefergebnis;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Antwortart;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Antwortentscheidung;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Antwortfrist;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Eingangsbewertung;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Eingangsbewertung.Ausgang;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Eingangsbewertung.Bewertung;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Eingangsbewertung.Nachrichtenbewertung;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Eingangsbewertung.Vorfallbewertung;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Frist;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversionswahl;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class InterchangePruefen {

  private final Formatversionswahl wahl;
  private final Eingangsbewertung bewertung;
  private final Nachrichten nachrichten;
  private final Pruefergebnisse ergebnisse;
  private final ApplicationEventPublisher ereignisse;
  private final Werktagskalender kalender;
  private final Clock uhr;

  InterchangePruefen(
      Formatversionswahl wahl,
      Eingangsbewertung bewertung,
      Nachrichten nachrichten,
      Pruefergebnisse ergebnisse,
      ApplicationEventPublisher ereignisse,
      Werktagskalender kalender,
      Clock uhr) {
    this.wahl = wahl;
    this.bewertung = bewertung;
    this.nachrichten = nachrichten;
    this.ergebnisse = ergebnisse;
    this.ereignisse = ereignisse;
    this.kalender = kalender;
    this.uhr = uhr;
  }

  private record Eingang(UUID interchange, String mandant, Instant empfangenUm, Instant jetzt) {}

  @ApplicationModuleListener
  void gelesen(InterchangeGelesen gelesen) {
    var eingang =
        new Eingang(
            gelesen.interchange(), gelesen.mandant(), gelesen.empfangenUm(), Instant.now(uhr));
    var kopf = gelesen.unb().kopf();
    var umschlag = new Umschlag(kopf.empfaenger(), Contrl.Partnerangabe.aus(kopf.absender()));
    var typ =
        gelesen.nachrichten().stream().map(nachricht -> nachricht.kennung().typ()).findFirst();
    verbuche(
        bewertung.gelesen(
            kopf,
            gelesen.unb().segment(),
            gelesen.dublette(),
            gelesen.mandant(),
            gelesen.empfangenUm(),
            eingang.jetzt(),
            nummern(gelesen.interchange()),
            gelesen.nachrichten().stream()
                .map(nachricht ->
                    new Eingangsbewertung.Eingangsnachricht(
                        nachricht.nachricht(), nachricht.kennung()))
                .toList(),
            nachricht -> nachrichten.rohling(gelesen.mandant(), nachricht)),
        eingang,
        Optional.of(umschlag),
        typ);
  }

  @ApplicationModuleListener
  void unlesbar(InterchangeUnlesbar unlesbar) {
    var eingang =
        new Eingang(
            unlesbar.interchange(), unlesbar.mandant(), unlesbar.empfangenUm(), Instant.now(uhr));
    Optional<Segment> unb =
        switch (unlesbar.unb()) {
          case Unb.Gelesen(var _, var segment) -> Optional.of(segment);
          case Unb.Roh(var segment) -> Optional.of(segment);
          case Unb.Unbrauchbar _ -> Optional.empty();
        };
    var umschlag = unb.flatMap(InterchangePruefen::umschlag);
    var typ =
        unlesbar
            .nachrichtentyp()
            .or(() ->
                unlesbar.befunde().stream()
                    .flatMap(befund -> befund.nachricht().stream())
                    .map(bezug -> bezug.kennung().komponente(0))
                    .findFirst());
    verbuche(
        bewertung.unlesbar(
            umschlag.isPresent() ? unb : Optional.empty(),
            typ,
            unlesbar.befunde().stream().map(InterchangePruefen::parserfehler).toList(),
            eingang.jetzt()),
        eingang,
        umschlag,
        typ);
  }

  @ApplicationModuleListener
  void abgebrochen(InterchangeAbgebrochen abgebrochen) {
    var grund =
        switch (abgebrochen.grund()) {
          case LESEZEIT_UEBERSCHRITTEN, LESEN_FEHLGESCHLAGEN -> Klaerungsgrund.LESEN_ABGEBROCHEN;
          case NACHRICHT_ZU_GROSS -> Klaerungsgrund.NACHRICHT_ZU_GROSS;
          case ABSENDER_NICHT_IM_KANAL -> Klaerungsgrund.ABSENDER_NICHT_IM_KANAL;
        };
    verbuche(
        bewertung.abgebrochen(grund),
        new Eingang(
            abgebrochen.interchange(),
            abgebrochen.mandant(),
            abgebrochen.empfangenUm(),
            Instant.now(uhr)),
        Optional.empty(),
        Optional.empty());
  }

  private void verbuche(
      Bewertung bewertung, Eingang eingang, Optional<Umschlag> umschlag, Optional<String> typ) {
    var version =
        bewertung.nachrichten().stream()
            .flatMap(nachricht -> nachricht.version().stream())
            .findFirst();
    var datei =
        new Pruefergebnis(
            UUID.randomUUID(),
            eingang.mandant(),
            eingang.interchange(),
            Optional.empty(),
            typ.orElse("UNBEKANNT"),
            version.map(stand -> stand.gueltigAb()),
            version.map(stand -> stand.regelstand().alsText()),
            bewertung.gesamt(),
            List.of(),
            List.of(),
            eingang.empfangenUm(),
            eingang.jetzt());
    if (!ergebnisse.anlegen(datei)) {
      return;
    }
    var toleranz =
        wahl.gueltig(eingang.empfangenUm())
            .or(() -> wahl.gueltig(eingang.jetzt()))
            .map(stand -> stand.antwort().fristtoleranz())
            .orElse(List.of());
    var contrlfrist =
        Antwortfrist.fuer(Antwortart.CONTRL, typ, eingang.empfangenUm(), kalender, toleranz);
    var aperakfrist =
        Antwortfrist.fuer(Antwortart.APERAK, typ, eingang.empfangenUm(), kalender, toleranz);
    List<Pruefergebnis> jeNachricht =
        bewertung.nachrichten().stream()
            .map(nachricht -> nachrichtenergebnis(nachricht, eingang))
            .toList();
    jeNachricht.forEach(ergebnisse::anlegen);
    switch (bewertung.antwort()) {
      case Antwortentscheidung.ContrlSenden(var contrl) -> {
        var auftrag = UUID.randomUUID();
        ergebnisse.anlegen(
            zeile(
                eingang,
                datei,
                Optional.of(auftrag),
                Antwortzeile.Art.CONTRL,
                Optional.empty(),
                List.of(),
                contrlfrist,
                Optional.empty()));
        ereignisse.publishEvent(
            ContrlZumVersand.aus(
                auftrag, eingang.mandant(), umschlag.orElseThrow(), contrl, eingang.jetzt()));
        ereignisse.publishEvent(
            new PruefungFehlgeschlagen.UebertragungsdateiAbgelehnt(
                datei.id(), eingang.interchange(), eingang.mandant(), auftrag));
      }
      case Antwortentscheidung.AperakdateienSenden(var fehlermeldung, var anerkennungen) -> {
        var fehlerauftrag = UUID.randomUUID();
        var anerkennungsauftrag = UUID.randomUUID();
        fehlermeldung.ifPresent(aperak ->
            ereignisse.publishEvent(
                AntwortdateiZumVersand.aus(
                    fehlerauftrag,
                    eingang.mandant(),
                    umschlag.orElseThrow(),
                    List.of(aperak),
                    eingang.jetzt())));
        if (!anerkennungen.isEmpty()) {
          ereignisse.publishEvent(
              AntwortdateiZumVersand.aus(
                  anerkennungsauftrag,
                  eingang.mandant(),
                  umschlag.orElseThrow(),
                  anerkennungen,
                  eingang.jetzt()));
        }
        for (int i = 0; i < jeNachricht.size(); i++) {
          antworten(
              bewertung.nachrichten().get(i),
              jeNachricht.get(i),
              eingang,
              fehlerauftrag,
              anerkennungsauftrag,
              aperakfrist);
        }
      }
      case Antwortentscheidung.KeineAntwort _ -> {
        for (int i = 0; i < jeNachricht.size(); i++) {
          var ergebnis = jeNachricht.get(i);
          var nachricht = bewertung.nachrichten().get(i);
          nachricht.vorfaelle().stream()
              .filter(vorfall -> vorfall.ausgang() == Ausgang.KLAERUNG)
              .forEach(vorfall -> klaerung(ergebnis, eingang, nachricht, vorfall, aperakfrist));
        }
      }
    }
    bewertung
        .klaerung()
        .ifPresent(grund -> {
          ergebnisse.anlegen(
              zeile(
                  eingang,
                  datei,
                  Optional.empty(),
                  Antwortzeile.Art.KLAERUNG,
                  Optional.empty(),
                  List.of(),
                  contrlfrist,
                  Optional.of(grund)));
          ereignisse.publishEvent(
              new PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung(
                  datei.id(),
                  eingang.interchange(),
                  eingang.mandant(),
                  grund,
                  contrlfrist.faelligBis()));
        });
    for (int i = 0; i < jeNachricht.size(); i++) {
      var nachricht = bewertung.nachrichten().get(i);
      if (nachricht.version().isEmpty()) {
        continue;
      }
      ereignisse.publishEvent(
          new NachrichtGeprueft(
              jeNachricht.get(i).id(),
              nachricht.nachricht(),
              eingang.interchange(),
              eingang.mandant(),
              nachricht.typ(),
              nachricht.version().get().gueltigAb(),
              eingang.empfangenUm(),
              nachricht.vorfaelle().stream()
                  .filter(vorfall -> vorfall.ausgang() == Ausgang.ANERKANNT)
                  .map(vorfall ->
                      new VerarbeitbarerGeschaeftsvorfall(
                          vorfall.position(),
                          vorfall.vorgangsnummer(),
                          vorfall.pruefidentifikator().orElseThrow()))
                  .toList()));
    }
  }

  private void antworten(
      Nachrichtenbewertung nachricht,
      Pruefergebnis ergebnis,
      Eingang eingang,
      UUID fehlerauftrag,
      UUID anerkennungsauftrag,
      Frist frist) {
    if (nachricht.kopffehler()) {
      var codes =
          nachricht.vorfaelle().isEmpty()
              ? List.<String>of()
              : nachricht.vorfaelle().getFirst().fehlercodes();
      ergebnisse.anlegen(
          zeile(
              eingang,
              ergebnis,
              Optional.of(fehlerauftrag),
              Antwortzeile.Art.APERAK_313,
              Optional.empty(),
              codes,
              frist,
              Optional.empty()));
      ereignisse.publishEvent(
          new PruefungFehlgeschlagen.NachrichtAbgelehnt(
              ergebnis.id(),
              eingang.interchange(),
              eingang.mandant(),
              nachricht.nachricht(),
              fehlerauftrag,
              codes));
      return;
    }
    for (var vorfall : nachricht.vorfaelle()) {
      switch (vorfall.ausgang()) {
        case ANERKANNT ->
            ergebnisse.anlegen(
                zeile(
                    eingang,
                    ergebnis,
                    Optional.of(anerkennungsauftrag),
                    Antwortzeile.Art.APERAK_312,
                    vorfall.vorgangsnummer(),
                    List.of(),
                    frist,
                    Optional.empty()));
        case ABGELEHNT -> {
          ergebnisse.anlegen(
              zeile(
                  eingang,
                  ergebnis,
                  Optional.of(fehlerauftrag),
                  Antwortzeile.Art.APERAK_313,
                  vorfall.vorgangsnummer(),
                  vorfall.fehlercodes(),
                  frist,
                  Optional.empty()));
          ereignisse.publishEvent(
              new PruefungFehlgeschlagen.GeschaeftsvorfallAbgelehnt(
                  ergebnis.id(),
                  eingang.interchange(),
                  eingang.mandant(),
                  nachricht.nachricht(),
                  vorfall.position(),
                  vorfall.vorgangsnummer(),
                  fehlerauftrag,
                  vorfall.fehlercodes(),
                  vorfall.klaerung()));
        }
        case KLAERUNG -> klaerung(ergebnis, eingang, nachricht, vorfall, frist);
      }
    }
  }

  private void klaerung(
      Pruefergebnis ergebnis,
      Eingang eingang,
      Nachrichtenbewertung nachricht,
      Vorfallbewertung vorfall,
      Frist frist) {
    ergebnisse.anlegen(
        zeile(
            eingang,
            ergebnis,
            Optional.empty(),
            Antwortzeile.Art.KLAERUNG,
            vorfall.vorgangsnummer(),
            List.of(),
            frist,
            Optional.of(Klaerungsgrund.PID_OHNE_SCHABLONE)));
    ereignisse.publishEvent(
        new PruefungFehlgeschlagen.GeschaeftsvorfallZurKlaerung(
            ergebnis.id(),
            eingang.interchange(),
            eingang.mandant(),
            nachricht.nachricht(),
            vorfall.position(),
            vorfall.vorgangsnummer(),
            Klaerungsgrund.PID_OHNE_SCHABLONE,
            frist.faelligBis()));
  }

  private static Antwortzeile zeile(
      Eingang eingang,
      Pruefergebnis ergebnis,
      Optional<UUID> auftrag,
      Antwortzeile.Art art,
      Optional<String> vorgangsnummer,
      List<String> fehlercodes,
      Frist frist,
      Optional<Klaerungsgrund> klaerung) {
    return new Antwortzeile(
        UUID.randomUUID(),
        eingang.mandant(),
        ergebnis.id(),
        auftrag,
        art,
        vorgangsnummer,
        fehlercodes,
        frist,
        klaerung,
        eingang.jetzt());
  }

  private static Pruefergebnis nachrichtenergebnis(
      Nachrichtenbewertung nachricht, Eingang eingang) {
    return new Pruefergebnis(
        UUID.randomUUID(),
        eingang.mandant(),
        eingang.interchange(),
        Optional.of(nachricht.nachricht()),
        nachricht.typ(),
        nachricht.version().map(stand -> stand.gueltigAb()),
        nachricht.version().map(stand -> stand.regelstand().alsText()),
        nachricht.ergebnis(),
        nachricht.verstoesse(),
        nachricht.nichtGeprueft(),
        eingang.empfangenUm(),
        eingang.jetzt());
  }

  private static Optional<Umschlag> umschlag(Segment unb) {
    try {
      var wir =
          new MarktpartnerId(unb.komponente(2, 0), Vergabestelle.ausUnbCode(unb.komponente(2, 1)));
      return Optional.of(
          new Umschlag(wir, new Contrl.Partnerangabe(unb.komponente(1, 0), unb.komponente(1, 1))));
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }

  private static Eingangsbewertung.Parserfehler parserfehler(Syntaxbefund befund) {
    return new Eingangsbewertung.Parserfehler(
        befund.ebene(),
        Syntaxfehlercode.fuer(befund.grund(), befund.ebene()),
        befund.nachricht().map(Syntaxbefund.Nachrichtenbezug::referenz),
        befund.nachricht().map(Syntaxbefund.Nachrichtenbezug::kennung),
        befund.nachricht().map(Syntaxbefund.Nachrichtenbezug::segmentposition).orElse(0),
        befund.elementposition(),
        befund.komponentenposition());
  }

  private static String nummern(UUID interchange) {
    return interchange.toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
  }
}
