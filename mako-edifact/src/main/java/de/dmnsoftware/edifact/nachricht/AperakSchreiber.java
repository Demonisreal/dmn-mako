package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Segment;
import java.util.List;

final class AperakSchreiber {

  List<Segment> schreiben(Aperak aperak) {
    var bau =
        new Segmentbau()
            .segment(
                "BGM",
                Datenelement.of(aperak.dokumentenname()),
                Datenelement.of(aperak.dokumentennummer()))
            .dtm("137", aperak.nachrichtendatum())
            .rff("ACE", aperak.bezugDatenaustausch())
            .dtm("171", aperak.bezugsdatum());
    aperak.bezugDokument().ifPresent(dokument -> bau.rff("AGO", dokument));
    aperak.bezugVorgang().ifPresent(vorgang -> bau.rff("TN", vorgang));
    bau.nad("MS", aperak.absender()).nad("MR", aperak.empfaenger());
    for (var fehler : aperak.anwendungsfehler()) {
      bau.segment("ERC", Datenelement.of(fehler.fehlercode()));
      freitext(bau, "ABO", fehler.information());
      bau.rff("ACW", fehler.nachrichtenreferenz()).rff("AGO", fehler.dokumentennummer());
      fehler.vorgangsnummer().ifPresent(vorgang -> bau.rff("TN", vorgang));
      freitext(bau, "Z02", fehler.fehlerort());
    }
    return bau.segmente();
  }

  private static void freitext(Segmentbau bau, String qualifier, List<String> teile) {
    if (!teile.isEmpty()) {
      bau.segment(
          "FTX",
          Datenelement.of(qualifier),
          Datenelement.LEER,
          Datenelement.LEER,
          new Datenelement(teile));
    }
  }
}
