package de.dmnsoftware.edifact.interchange;

import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.LeseGrenzen;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.SegmentSchreiber;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class InterchangeSchreiber {

  private static final Set<String> HUELLE = Set.of("UNB", "UNZ", "UNH", "UNT", "UNG", "UNE");

  private final SegmentSchreiber schreiber;
  private final LeseGrenzen grenzen;
  private final String referenz;
  private int nachrichten;
  private boolean defekt;

  public InterchangeSchreiber(OutputStream ausgabe, Trennzeichen trennzeichen, Interchangekopf kopf)
      throws IOException {
    this(ausgabe, trennzeichen, LeseGrenzen.STANDARD, kopf);
  }

  public InterchangeSchreiber(
      OutputStream ausgabe, Trennzeichen trennzeichen, LeseGrenzen grenzen, Interchangekopf kopf)
      throws IOException {
    this(ausgabe, trennzeichen, grenzen, kopf.alsUnb());
  }

  public InterchangeSchreiber(OutputStream ausgabe, Trennzeichen trennzeichen, Segment unb)
      throws IOException {
    this(ausgabe, trennzeichen, LeseGrenzen.STANDARD, unb);
  }

  private InterchangeSchreiber(
      OutputStream ausgabe, Trennzeichen trennzeichen, LeseGrenzen grenzen, Segment unb)
      throws IOException {
    if (!unb.tag().equals("UNB") || unb.komponente(4, 0).isEmpty()) {
      throw new IllegalArgumentException("Interchange beginnt mit einem UNB samt Referenz");
    }
    this.schreiber = new SegmentSchreiber(ausgabe, trennzeichen, grenzen);
    this.grenzen = grenzen;
    this.referenz = unb.komponente(4, 0);
    schreiber.schreibe(unb);
  }

  public void nachricht(Nachrichtenkopf nachrichtenkopf, List<Segment> segmente)
      throws IOException {
    pruefeNutzbar();
    try {
      if (segmente.size() + 2 > grenzen.segmenteJeNachricht()) {
        throw new IllegalArgumentException(
            "Nachricht hat mehr als " + grenzen.segmenteJeNachricht() + " Segmente");
      }
      if (nachrichten + 1 > grenzen.nachrichtenJeInterchange()) {
        throw new IllegalArgumentException(
            "Interchange hat mehr als " + grenzen.nachrichtenJeInterchange() + " Nachrichten");
      }
      for (var segment : segmente) {
        if (HUELLE.contains(segment.tag())) {
          throw new IllegalArgumentException(
              segment.tag() + " setzt der InterchangeSchreiber selbst");
        }
      }
      var nachricht = new ArrayList<Segment>(segmente.size() + 2);
      nachricht.add(unh(nachrichtenkopf));
      nachricht.addAll(segmente);
      nachricht.add(
          new Segment(
              "UNT",
              Datenelement.of(Integer.toString(segmente.size() + 2)),
              Datenelement.of(nachrichtenkopf.referenz())));
      schreiber.schreibe(nachricht);
      nachrichten++;
    } catch (IOException | RuntimeException e) {
      defekt = true;
      throw e;
    }
  }

  public void abschliessen() throws IOException {
    pruefeNutzbar();
    if (nachrichten == 0) {
      defekt = true;
      throw new IllegalStateException("Ein Interchange braucht mindestens eine Nachricht");
    }
    try {
      schreiber.schreibe(
          new Segment(
              "UNZ", Datenelement.of(Integer.toString(nachrichten)), Datenelement.of(referenz)));
      schreiber.flush();
    } catch (IOException | RuntimeException e) {
      defekt = true;
      throw e;
    }
  }

  private void pruefeNutzbar() {
    if (defekt) {
      throw new IllegalStateException("Schreiber ist nach einem Fehler nicht mehr nutzbar");
    }
  }

  private static Segment unh(Nachrichtenkopf kopf) {
    var uebermittlung =
        kopf.uebermittlung()
            .map(status ->
                Datenelement.of(
                    Integer.toString(status.folgenummer()), status.ersteOderLetzte().orElse("")))
            .orElse(Datenelement.LEER);
    return new Segment(
            "UNH",
            Datenelement.of(kopf.referenz()),
            kopf.kennung().alsDatenelement(),
            Datenelement.of(kopf.zuordnungsreferenz().orElse("")),
            uebermittlung)
        .gekuerzt();
  }
}
