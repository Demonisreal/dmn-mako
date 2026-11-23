package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Segment;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

final class ContrlSchreiber {

  List<Segment> schreiben(Contrl contrl) {
    var antwort = contrl.antwort();
    var bau =
        new Segmentbau()
            .segment(
                "UCI",
                Datenelement.of(antwort.datenaustauschreferenz()),
                partner(antwort.absender()),
                partner(antwort.empfaenger()),
                Datenelement.of(antwort.aktion().code()),
                code(antwort.fehlercode()),
                Datenelement.of(antwort.servicesegment().orElse("")),
                stelle(antwort.fehlerstelle()));
    for (var nachricht : contrl.nachrichten()) {
      bau.segment(
          "UCM",
          Datenelement.of(nachricht.nachrichtenreferenz()),
          nachricht.kennung(),
          Datenelement.of(nachricht.aktion().code()),
          code(nachricht.fehlercode()),
          Datenelement.of(nachricht.servicesegment().orElse("")),
          stelle(nachricht.fehlerstelle()));
      for (var segmentfehler : nachricht.segmentfehler()) {
        bau.segment(
            "UCS",
            Datenelement.of(Integer.toString(segmentfehler.segmentposition())),
            code(segmentfehler.fehlercode()));
        for (var elementfehler : segmentfehler.elementfehler()) {
          bau.segment(
              "UCD",
              Datenelement.of(Integer.toString(elementfehler.fehlercode())),
              stelle(Optional.of(elementfehler.stelle())));
        }
      }
    }
    return bau.segmente();
  }

  private static Datenelement partner(Contrl.Partnerangabe partner) {
    return Datenelement.of(partner.id(), partner.qualifier());
  }

  private static Datenelement code(OptionalInt fehlercode) {
    return Datenelement.of(fehlercode.isPresent() ? Integer.toString(fehlercode.getAsInt()) : "");
  }

  private static Datenelement stelle(Optional<Contrl.Fehlerstelle> fehlerstelle) {
    return fehlerstelle
        .map(stelle ->
            Datenelement.of(
                Integer.toString(stelle.elementposition()),
                stelle.komponentenposition().isPresent()
                    ? Integer.toString(stelle.komponentenposition().getAsInt())
                    : ""))
        .orElse(Datenelement.LEER);
  }
}
