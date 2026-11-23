package de.dmnsoftware.mako.pruefung.internal.application;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.InterchangeSchreiber;
import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.nachricht.Nachrichtenschreiber;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import de.dmnsoftware.mako.pruefung.api.Ausgangsbefund;
import de.dmnsoftware.mako.pruefung.api.Ausgangspruefung;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.AhbPruefer;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Pruefzeit;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Syntaxpruefer;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Vorfallergebnis;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversionswahl;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class AusgangPruefen implements Ausgangspruefung {

  private final Formatversionswahl wahl;

  AusgangPruefen(Formatversionswahl wahl) {
    this.wahl = wahl;
  }

  @Override
  public Ausgangsbefund pruefe(String mandant, Utilmd utilmd) {
    var version =
        wahl.waehle(utilmd.kopf().kennung(), utilmd.nachrichtendatum())
            .orElseThrow(() ->
                new IllegalStateException(
                    "Kein Regelstand für "
                        + utilmd.kopf().kennung()
                        + " am "
                        + utilmd.nachrichtendatum()));
    var regelstand = version.regelstand().alsText();
    var rohling = rohling(utilmd);
    var syntax = new Syntaxpruefer(version).pruefe(rohling);
    List<Ausgangsbefund.Ausgangsverstoss> verstoesse = new ArrayList<>();
    for (var befund : syntax.befunde()) {
      verstoesse.add(
          new Ausgangsbefund.Ausgangsverstoss(
              Ausgangsbefund.Art.SYNTAX,
              String.valueOf(befund.fehler().code()),
              "",
              List.of(befund.tag() + " an Stelle " + befund.segmentposition())));
    }
    if (verstoesse.isEmpty()) {
      var erc = version.antwort().erc();
      var ahb =
          new AhbPruefer(version, rohling.unb(), utilmd.nachrichtendatum(), Trennzeichen.STANDARD)
              .pruefe("UTILMD", syntax, _ -> true, Pruefzeit.UNBEGRENZT);
      var alle = new ArrayList<>(ahb.kopf().verstoesse());
      for (var vorfall : ahb.vorfaelle()) {
        if (vorfall instanceof Vorfallergebnis.Geprueft(var _, var befund)) {
          alle.addAll(befund.verstoesse());
        } else {
          verstoesse.add(
              new Ausgangsbefund.Ausgangsverstoss(
                  Ausgangsbefund.Art.OHNE_SCHABLONE,
                  "",
                  "",
                  List.of(
                      "Keine Schablone für "
                          + vorfall.vorfall().pruefidentifikator().orElse("den Vorgang"))));
        }
      }
      for (var verstoss : alle) {
        verstoesse.add(
            new Ausgangsbefund.Ausgangsverstoss(
                Ausgangsbefund.Art.AHB,
                erc.fuer(verstoss.art()).erc(),
                verstoss.bedingung().map(id -> "[" + id.nummer() + "]").orElse(""),
                verstoss.ort().teile()));
      }
    }
    return verstoesse.isEmpty()
        ? new Ausgangsbefund.Fehlerfrei(regelstand)
        : new Ausgangsbefund.Fehlerhaft(regelstand, verstoesse);
  }

  private static Nachrichtenrohling rohling(Utilmd utilmd) {
    var kopf =
        new Interchangekopf(
            utilmd.absender(),
            utilmd.empfaenger(),
            utilmd.nachrichtendatum(),
            "AUSGANG",
            Optional.empty(),
            false);
    var ausgabe = new ByteArrayOutputStream();
    try {
      var schreiber = new InterchangeSchreiber(ausgabe, Trennzeichen.STANDARD, kopf);
      schreiber.nachricht(
          utilmd.kopf(), new Nachrichtenschreiber(Trennzeichen.STANDARD).schreiben(utilmd));
      schreiber.abschliessen();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(ausgabe.toByteArray()))) {
      return new Nachrichtensammler(leser).next();
    }
  }
}
