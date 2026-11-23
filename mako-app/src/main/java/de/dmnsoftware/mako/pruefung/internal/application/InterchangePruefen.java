package de.dmnsoftware.mako.pruefung.internal.application;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.Syntaxfehlercode;
import de.dmnsoftware.kalender.Werktagskalender;
import de.dmnsoftware.mako.edifact.api.AntwortdateiZumVersand;
import de.dmnsoftware.mako.edifact.api.ContrlZumVersand;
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
import de.dmnsoftware.mako.pruefung.api.Zuordnungsauskunft;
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
      Zuordnungsauskunft zuordnung,
      Nachrichten nachrichten,
      Pruefergebnisse ergebnisse,
      ApplicationEventPublisher ereignisse,
      Werktagskalender kalender,
      Clock uhr) {
    this.wahl = wahl;
    this.bewertung = new Eingangsbewertung(wahl, zuordnung);
    this.nachrichten = nachrichten;
    this.ergebnisse = ergebnisse;
    this.ereignisse = ereignisse;
    this.kalender = kalender;
    this.uhr = uhr;
  }

  @ApplicationModuleListener
  void gelesen(InterchangeGelesen eingang) {
    var jetzt = Instant.now(uhr);
    var kopf = eingang.unb().kopf();
    var umschlag = new Umschlag(kopf.empfaenger(), Contrl.Partnerangabe.aus(kopf.absender()));
    if (eingang.dublette()) {
      var code =
          Syntaxfehlercode.fuer(EdifactSyntaxFehler.Grund.DUBLETTE, EdifactSyntaxFehler.Ebene.UCI);
      verbuche(
          bewertung.dublette(eingang.unb().segment(), code, jetzt),
          eingang.interchange(),
          eingang.mandant(),
          eingang.empfangenUm(),
          Optional.of(umschlag),
          "",
          jetzt);
      return;
    }
    var gelesen =
        eingang.nachrichten().stream()
            .map(nachricht ->
                new Eingangsbewertung.Eingangsnachricht(
                    nachricht.nachricht(), nachrichten.rohling(nachricht.nachricht())))
            .toList();
    var typ =
        eingang.nachrichten().isEmpty() ? "" : eingang.nachrichten().getFirst().kennung().typ();
    verbuche(
        bewertung.gelesen(
            kopf,
            eingang.unb().segment(),
            eingang.mandant(),
            eingang.empfangenUm(),
            jetzt,
            nummern(eingang.interchange()),
            gelesen),
        eingang.interchange(),
        eingang.mandant(),
        eingang.empfangenUm(),
        Optional.of(umschlag),
        typ,
        jetzt);
  }

  @ApplicationModuleListener
  void unlesbar(InterchangeUnlesbar eingang) {
    var jetzt = Instant.now(uhr);
    Optional<Segment> unb =
        switch (eingang.unb()) {
          case Unb.Gelesen(var _, var segment) -> Optional.of(segment);
          case Unb.Roh(var segment) -> Optional.of(segment);
          case Unb.Unbrauchbar _ -> Optional.empty();
        };
    var umschlag = unb.flatMap(InterchangePruefen::umschlag);
    var fehler = eingang.befunde().stream().map(InterchangePruefen::parserfehler).toList();
    var typ =
        eingang.befunde().stream()
            .flatMap(befund -> befund.nachricht().stream())
            .map(bezug -> bezug.kennung().komponente(0))
            .findFirst()
            .orElse("");
    verbuche(
        bewertung.unlesbar(umschlag.isPresent() ? unb : Optional.empty(), fehler, jetzt),
        eingang.interchange(),
        eingang.mandant(),
        eingang.empfangenUm(),
        umschlag,
        typ,
        jetzt);
  }

  private void verbuche(
      Bewertung bewertung,
      UUID interchange,
      String mandant,
      Instant empfangenUm,
      Optional<Umschlag> umschlag,
      String typ,
      Instant jetzt) {
    var version =
        bewertung.nachrichten().stream()
            .flatMap(nachricht -> nachricht.version().stream())
            .findFirst();
    var datei =
        new Pruefergebnis(
            UUID.randomUUID(),
            mandant,
            interchange,
            Optional.empty(),
            typ.isEmpty() ? "UNBEKANNT" : typ,
            version.map(stand -> stand.gueltigAb()),
            version.map(stand -> stand.regelstand().alsText()),
            bewertung.gesamt(),
            List.of(),
            List.of(),
            empfangenUm,
            jetzt);
    if (!ergebnisse.anlegen(datei)) {
      return;
    }
    var toleranz =
        wahl.gueltig(empfangenUm).map(stand -> stand.antwort().fristtoleranz()).orElse(List.of());
    List<Pruefergebnis> jeNachricht =
        bewertung.nachrichten().stream()
            .map(nachricht ->
                nachrichtenergebnis(nachricht, mandant, interchange, empfangenUm, jetzt))
            .toList();
    jeNachricht.forEach(ergebnisse::anlegen);
    switch (bewertung.antwort()) {
      case Antwortentscheidung.ContrlSenden(var contrl) -> {
        var auftrag = UUID.randomUUID();
        var frist = Antwortfrist.fuer(Antwortart.CONTRL, typ, empfangenUm, kalender, toleranz);
        ergebnisse.anlegen(
            new Antwortzeile(
                UUID.randomUUID(),
                mandant,
                datei.id(),
                auftrag,
                Antwortzeile.Art.CONTRL,
                Optional.empty(),
                List.of(),
                frist.faelligBis(),
                jetzt));
        ereignisse.publishEvent(
            new ContrlZumVersand(auftrag, mandant, umschlag.orElseThrow(), contrl));
        ereignisse.publishEvent(
            new PruefungFehlgeschlagen.UebertragungsdateiAbgelehnt(
                datei.id(), interchange, mandant, auftrag));
      }
      case Antwortentscheidung.AperakdateienSenden(var fehlermeldung, var anerkennungen) -> {
        var frist = Antwortfrist.fuer(Antwortart.APERAK, typ, empfangenUm, kalender, toleranz);
        var fehlerauftrag = UUID.randomUUID();
        var anerkennungsauftrag = UUID.randomUUID();
        fehlermeldung.ifPresent(aperak ->
            ereignisse.publishEvent(
                new AntwortdateiZumVersand(
                    fehlerauftrag, mandant, umschlag.orElseThrow(), List.of(aperak))));
        if (!anerkennungen.isEmpty()) {
          ereignisse.publishEvent(
              new AntwortdateiZumVersand(
                  anerkennungsauftrag, mandant, umschlag.orElseThrow(), anerkennungen));
        }
        for (int i = 0; i < jeNachricht.size(); i++) {
          antworten(
              bewertung.nachrichten().get(i),
              jeNachricht.get(i),
              interchange,
              mandant,
              fehlerauftrag,
              anerkennungsauftrag,
              frist,
              jetzt);
        }
      }
      case Antwortentscheidung.KeineAntwort _ -> {
        for (int i = 0; i < jeNachricht.size(); i++) {
          klaerungen(bewertung.nachrichten().get(i), jeNachricht.get(i), interchange, mandant);
        }
      }
    }
    bewertung
        .klaerung()
        .ifPresent(grund ->
            ereignisse.publishEvent(
                new PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung(
                    datei.id(), interchange, mandant, grund)));
    for (int i = 0; i < jeNachricht.size(); i++) {
      var nachricht = bewertung.nachrichten().get(i);
      if (nachricht.version().isEmpty()) {
        continue;
      }
      ereignisse.publishEvent(
          new NachrichtGeprueft(
              jeNachricht.get(i).id(),
              nachricht.nachricht(),
              interchange,
              mandant,
              nachricht.typ(),
              nachricht.version().get().gueltigAb(),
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
      UUID interchange,
      String mandant,
      UUID fehlerauftrag,
      UUID anerkennungsauftrag,
      Frist frist,
      Instant jetzt) {
    if (nachricht.kopffehler()) {
      var codes =
          nachricht.vorfaelle().isEmpty()
              ? List.<String>of()
              : nachricht.vorfaelle().getFirst().fehlercodes();
      ergebnisse.anlegen(
          new Antwortzeile(
              UUID.randomUUID(),
              mandant,
              ergebnis.id(),
              fehlerauftrag,
              Antwortzeile.Art.APERAK_313,
              Optional.empty(),
              codes,
              frist.faelligBis(),
              jetzt));
      ereignisse.publishEvent(
          new PruefungFehlgeschlagen.NachrichtAbgelehnt(
              ergebnis.id(), interchange, mandant, nachricht.nachricht(), fehlerauftrag, codes));
      return;
    }
    for (var vorfall : nachricht.vorfaelle()) {
      switch (vorfall.ausgang()) {
        case ANERKANNT ->
            ergebnisse.anlegen(
                new Antwortzeile(
                    UUID.randomUUID(),
                    mandant,
                    ergebnis.id(),
                    anerkennungsauftrag,
                    Antwortzeile.Art.APERAK_312,
                    vorfall.vorgangsnummer(),
                    List.of(),
                    frist.faelligBis(),
                    jetzt));
        case ABGELEHNT -> {
          ergebnisse.anlegen(
              new Antwortzeile(
                  UUID.randomUUID(),
                  mandant,
                  ergebnis.id(),
                  fehlerauftrag,
                  Antwortzeile.Art.APERAK_313,
                  vorfall.vorgangsnummer(),
                  vorfall.fehlercodes(),
                  frist.faelligBis(),
                  jetzt));
          ereignisse.publishEvent(
              new PruefungFehlgeschlagen.GeschaeftsvorfallAbgelehnt(
                  ergebnis.id(),
                  interchange,
                  mandant,
                  nachricht.nachricht(),
                  vorfall.position(),
                  vorfall.vorgangsnummer(),
                  fehlerauftrag,
                  vorfall.fehlercodes()));
        }
        case KLAERUNG -> klaerung(ergebnis, interchange, mandant, nachricht, vorfall);
      }
    }
  }

  private void klaerungen(
      Nachrichtenbewertung nachricht, Pruefergebnis ergebnis, UUID interchange, String mandant) {
    nachricht.vorfaelle().stream()
        .filter(vorfall -> vorfall.ausgang() == Ausgang.KLAERUNG)
        .forEach(vorfall -> klaerung(ergebnis, interchange, mandant, nachricht, vorfall));
  }

  private void klaerung(
      Pruefergebnis ergebnis,
      UUID interchange,
      String mandant,
      Nachrichtenbewertung nachricht,
      Vorfallbewertung vorfall) {
    ereignisse.publishEvent(
        new PruefungFehlgeschlagen.GeschaeftsvorfallZurKlaerung(
            ergebnis.id(),
            interchange,
            mandant,
            nachricht.nachricht(),
            vorfall.position(),
            vorfall.vorgangsnummer(),
            Klaerungsgrund.PID_OHNE_SCHABLONE));
  }

  private static Pruefergebnis nachrichtenergebnis(
      Nachrichtenbewertung nachricht,
      String mandant,
      UUID interchange,
      Instant empfangenUm,
      Instant jetzt) {
    return new Pruefergebnis(
        UUID.randomUUID(),
        mandant,
        interchange,
        Optional.of(nachricht.nachricht()),
        nachricht.typ(),
        nachricht.version().map(stand -> stand.gueltigAb()),
        nachricht.version().map(stand -> stand.regelstand().alsText()),
        nachricht.ergebnis(),
        nachricht.verstoesse(),
        nachricht.nichtGeprueft(),
        empfangenUm,
        jetzt);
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
