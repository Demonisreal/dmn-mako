package de.dmnsoftware.mako.pruefung.internal.domain.antwort;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Ebene;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Strukturbefund;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.TreeMap;

public final class Contrlbau {

  public record Segmentbefund(
      Ebene ebene, int code, int segmentposition, int elementposition, int komponentenposition) {

    public static Segmentbefund von(Strukturbefund befund) {
      return new Segmentbefund(
          befund.fehler().ebene(),
          befund.fehler().code(),
          befund.segmentposition(),
          befund.elementposition(),
          befund.komponentenposition());
    }
  }

  public record Nachrichtenfehler(
      String referenz, Datenelement kennung, OptionalInt fehlercode, List<Segmentbefund> befunde) {

    public Nachrichtenfehler {
      befunde = List.copyOf(befunde);
    }
  }

  private final Nachrichtenkennung kennung;

  public Contrlbau(Nachrichtenkennung kennung) {
    this.kennung = kennung;
  }

  public Contrl interchangefehler(String referenz, Segment unb, int fehlercode) {
    return new Contrl(
        new Nachrichtenkopf(referenz, kennung),
        antwort(unb, OptionalInt.of(fehlercode)),
        List.of());
  }

  public Contrl nachrichtenfehler(String referenz, Segment unb, List<Nachrichtenfehler> fehler) {
    return new Contrl(
        new Nachrichtenkopf(referenz, kennung),
        antwort(unb, OptionalInt.empty()),
        fehler.stream().map(Contrlbau::nachrichtenantwort).toList());
  }

  private static Contrl.Uebertragungsdateiantwort antwort(Segment unb, OptionalInt fehlercode) {
    return new Contrl.Uebertragungsdateiantwort(
        unb.komponente(4, 0),
        new Contrl.Partnerangabe(unb.komponente(1, 0), unb.komponente(1, 1)),
        new Contrl.Partnerangabe(unb.komponente(2, 0), unb.komponente(2, 1)),
        Contrl.Aktion.ZURUECKGEWIESEN,
        fehlercode,
        Optional.empty(),
        Optional.empty());
  }

  private static Contrl.Nachrichtenantwort nachrichtenantwort(Nachrichtenfehler fehler) {
    var segmente = new TreeMap<Integer, List<Segmentbefund>>();
    fehler
        .befunde()
        .forEach(befund ->
            segmente.computeIfAbsent(befund.segmentposition(), _ -> new ArrayList<>()).add(befund));
    List<Contrl.Segmentfehler> segmentfehler = new ArrayList<>();
    segmente.forEach((position, befunde) -> {
      var segmentcode =
          befunde.stream()
              .filter(befund -> befund.ebene() == Ebene.UCS)
              .mapToInt(Segmentbefund::code)
              .findFirst();
      var elementfehler =
          befunde.stream()
              .filter(befund -> befund.ebene() == Ebene.UCD)
              .map(befund ->
                  new Contrl.Datenelementfehler(
                      befund.code(),
                      new Contrl.Fehlerstelle(
                          befund.elementposition(),
                          befund.komponentenposition() > 0
                              ? OptionalInt.of(befund.komponentenposition())
                              : OptionalInt.empty())))
              .toList();
      segmentfehler.add(new Contrl.Segmentfehler(position, segmentcode, elementfehler));
    });
    return new Contrl.Nachrichtenantwort(
        fehler.referenz(),
        fehler.kennung(),
        Contrl.Aktion.ZURUECKGEWIESEN,
        fehler.fehlercode(),
        Optional.empty(),
        Optional.empty(),
        segmentfehler);
  }
}
