package de.dmnsoftware.edifact.testdaten;

import de.dmnsoftware.edifact.interchange.InterchangeSchreiber;
import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.nachricht.Nachricht;
import de.dmnsoftware.edifact.nachricht.Nachrichtenschreiber;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.stream.Stream;

public final class Testinterchange {

  private final Testkennungen kennungen;
  private final Instant erstellt;
  private final Trennzeichen trennzeichen;
  private final boolean test;

  public Testinterchange(Testkennungen kennungen, Instant erstellt) {
    this(kennungen, erstellt, Trennzeichen.STANDARD, true);
  }

  private Testinterchange(
      Testkennungen kennungen, Instant erstellt, Trennzeichen trennzeichen, boolean test) {
    this.kennungen = kennungen;
    this.erstellt = erstellt;
    this.trennzeichen = trennzeichen;
    this.test = test;
  }

  public Testinterchange mitTrennzeichen(Trennzeichen andere) {
    return new Testinterchange(kennungen, erstellt, andere, test);
  }

  public Testinterchange produktiv() {
    return new Testinterchange(kennungen, erstellt, trennzeichen, false);
  }

  public byte[] bytes(
      MarktpartnerId absender, MarktpartnerId empfaenger, Nachricht... nachrichten) {
    return bytes(absender, empfaenger, roh(nachrichten));
  }

  public byte[] bytes(
      MarktpartnerId absender, MarktpartnerId empfaenger, Rohnachricht... nachrichten) {
    var ausgabe = new ByteArrayOutputStream();
    try {
      schreibe(ausgabe, absender, empfaenger, nachrichten);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return ausgabe.toByteArray();
  }

  public void schreibe(
      OutputStream ausgabe,
      MarktpartnerId absender,
      MarktpartnerId empfaenger,
      Nachricht... nachrichten)
      throws IOException {
    schreibe(ausgabe, absender, empfaenger, roh(nachrichten));
  }

  public void schreibe(
      OutputStream ausgabe,
      MarktpartnerId absender,
      MarktpartnerId empfaenger,
      Rohnachricht... nachrichten)
      throws IOException {
    var anwendungsreferenz =
        Stream.of(nachrichten)
            .filter(nachricht -> nachricht.kopf().kennung().typ().equals("MSCONS"))
            .flatMap(nachricht -> nachricht.segmente().stream())
            .filter(segment -> segment.tag().equals("RFF") && segment.qualifier().equals("Z13"))
            .findFirst()
            .map(segment ->
                switch (segment.komponente(0, 1)) {
                  case "13017" -> "VL";
                  case "13018", "13025" -> "TL";
                  default -> "EM";
                });
    var kopf =
        new Interchangekopf(
            absender, empfaenger, erstellt, kennungen.referenz(), anwendungsreferenz, test);
    var schreiber = new InterchangeSchreiber(ausgabe, trennzeichen, kopf);
    for (var nachricht : nachrichten) {
      schreiber.nachricht(nachricht.kopf(), nachricht.segmente());
    }
    schreiber.abschliessen();
  }

  private Rohnachricht[] roh(Nachricht... nachrichten) {
    var schreiber = new Nachrichtenschreiber(trennzeichen);
    return Stream.of(nachrichten)
        .map(nachricht -> new Rohnachricht(nachricht.kopf(), schreiber.schreiben(nachricht)))
        .toArray(Rohnachricht[]::new);
  }
}
