package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Segment;
import java.util.List;

final class UtilmdSchreiber {

  List<Segment> schreiben(Utilmd utilmd) {
    var bau =
        new Segmentbau()
            .segment(
                "BGM",
                Datenelement.of(utilmd.kategorie()),
                Datenelement.of(utilmd.dokumentennummer()))
            .dtm("137", utilmd.nachrichtendatum())
            .nad("MS", utilmd.absender())
            .nad("MR", utilmd.empfaenger());
    for (var vorgang : utilmd.vorgaenge()) {
      bau.segment("IDE", Datenelement.of("24"), Datenelement.of(vorgang.vorgangsnummer()));
      vorgang.beginn().ifPresent(beginn -> bau.dtm("92", beginn));
      vorgang.ende().ifPresent(ende -> bau.dtm("93", ende));
      vorgang
          .transaktionsgrund()
          .ifPresent(grund ->
              bau.segment("STS", Datenelement.of("7"), Datenelement.LEER, Datenelement.of(grund)));
      for (var antwort : vorgang.antworten()) {
        bau.segment(
            "STS",
            Datenelement.of("E01"),
            Datenelement.LEER,
            Datenelement.of(antwort.code(), antwort.codeliste()));
      }
      for (var malo : vorgang.marktlokationen()) {
        bau.segment("LOC", Datenelement.of("Z16"), Datenelement.of(malo.id()));
      }
      for (var melo : vorgang.messlokationen()) {
        bau.segment("LOC", Datenelement.of("Z17"), Datenelement.of(melo.id()));
      }
      bau.rff("Z13", vorgang.pruefidentifikator().alsText());
      vorgang.bezugsvorgang().ifPresent(bezug -> bau.rff("TN", bezug));
    }
    return bau.segmente();
  }
}
