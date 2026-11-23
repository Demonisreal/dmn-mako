package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Segment;
import java.math.BigDecimal;
import java.util.List;

final class MsconsSchreiber {

  private final char dezimal;

  MsconsSchreiber(char dezimal) {
    this.dezimal = dezimal;
  }

  List<Segment> schreiben(Mscons mscons) {
    var bau =
        new Segmentbau()
            .segment(
                "BGM",
                Datenelement.of(mscons.dokumentenname()),
                Datenelement.of(mscons.dokumentennummer()),
                Datenelement.of(mscons.nachrichtenfunktion()))
            .dtm("137", mscons.nachrichtendatum())
            .rff("Z13", mscons.pruefidentifikator().alsText())
            .nad("MS", mscons.absender())
            .nad("MR", mscons.empfaenger())
            .segment("UNS", Datenelement.of("D"));
    for (var reihe : mscons.messreihen()) {
      bau.segment("NAD", Datenelement.of("DP"))
          .segment("LOC", Datenelement.of("172"), Datenelement.of(reihe.meldepunkt().id()));
      reihe
          .uebertragungszeitraum()
          .ifPresent(zeitraum -> bau.dtm("163", zeitraum.beginn()).dtm("164", zeitraum.ende()));
      for (var position : reihe.positionen()) {
        bau.segment("LIN", Datenelement.of(Integer.toString(position.positionsnummer())))
            .segment(
                "PIA",
                Datenelement.of("5"),
                Datenelement.of(position.kennzahl(), position.kennzahlart()));
        for (var messwert : position.werte()) {
          bau.segment(
              "QTY",
              Datenelement.of(
                  messwert.status().code(), zahl(messwert.menge()), messwert.einheit().orElse("")));
          switch (messwert.zeit()) {
            case Mscons.Messperiode(var beginn, var ende) ->
                bau.dtm("163", beginn).dtm("164", ende);
            case Mscons.Nutzungszeitpunkt(var zeitpunkt) -> bau.dtm("7", zeitpunkt);
          }
        }
      }
    }
    return bau.segmente();
  }

  private String zahl(BigDecimal menge) {
    return menge.toPlainString().replace('.', dezimal);
  }
}
