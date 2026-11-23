package de.dmnsoftware.edifact.interchange;

import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.syntax.GelesenesSegment;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;

public final class Nachrichtensammler implements Iterator<Nachrichtenrohling> {

  public static final long STANDARD_BYTES_JE_NACHRICHT = 4L * 1024 * 1024;

  private final InterchangeLeser leser;
  private final long bytesJeNachricht;
  private Ereignis.NachrichtBeginn beginn;
  private boolean defekt;

  public Nachrichtensammler(InterchangeLeser leser) {
    this(leser, STANDARD_BYTES_JE_NACHRICHT);
  }

  public Nachrichtensammler(InterchangeLeser leser, long bytesJeNachricht) {
    if (bytesJeNachricht < 1) {
      throw new IllegalArgumentException("Sammelgrenze zu klein");
    }
    this.leser = leser;
    this.bytesJeNachricht = bytesJeNachricht;
  }

  @Override
  public boolean hasNext() {
    if (defekt) {
      throw new IllegalStateException("Sammler ist nach einem Fehler nicht mehr nutzbar");
    }
    if (beginn == null && leser.hasNext()) {
      switch (naechstes()) {
        case Ereignis.NachrichtBeginn naechste -> beginn = naechste;
        case Ereignis.InterchangeEnde _ -> {}
        case Ereignis.Nutzsegment _, Ereignis.NachrichtEnde _ -> {
          defekt = true;
          throw new IllegalStateException("Leser steht mitten in einer Nachricht");
        }
      }
    }
    return beginn != null;
  }

  @Override
  public Nachrichtenrohling next() {
    if (!hasNext()) {
      throw new NoSuchElementException();
    }
    List<GelesenesSegment> segmente = new ArrayList<>();
    while (naechstes() instanceof Ereignis.Nutzsegment(var segment, var position)) {
      if (leser.stand().byteOffset() - beginn.unh().fundstelle().byteOffset() > bytesJeNachricht) {
        defekt = true;
        throw new EdifactSyntaxFehler(
                Grund.NACHRICHT_ZU_GROSS,
                "höchstens " + bytesJeNachricht + " Bytes je gesammelter Nachricht",
                segment,
                leser.trennzeichen(),
                1,
                1)
            .mitUnb(leser.unb().segment())
            .inNachricht(beginn.kopf().referenz(), beginn.unh().segment().element(1), position);
      }
      segmente.add(segment);
    }
    var rohling =
        new Nachrichtenrohling(
            leser.unb().segment(), beginn.kopf(), beginn.unh(), segmente, leser.trennzeichen());
    beginn = null;
    return rohling;
  }

  private Ereignis naechstes() {
    try {
      return leser.next();
    } catch (RuntimeException e) {
      defekt = true;
      throw e;
    }
  }
}
