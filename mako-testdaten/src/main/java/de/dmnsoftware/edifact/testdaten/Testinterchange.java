package de.dmnsoftware.edifact.testdaten;

import de.dmnsoftware.edifact.interchange.InterchangeSchreiber;
import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.nachricht.Mscons;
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
    var anwendungsreferenz =
        Stream.of(nachrichten)
            .filter(Mscons.class::isInstance)
            .map(Mscons.class::cast)
            .findFirst()
            .map(mscons ->
                switch (mscons.pruefidentifikator().nummer()) {
                  case 13017 -> "VL";
                  case 13018, 13025 -> "TL";
                  default -> "EM";
                });
    var kopf =
        new Interchangekopf(
            absender, empfaenger, erstellt, kennungen.referenz(), anwendungsreferenz, test);
    var schreiber = new InterchangeSchreiber(ausgabe, trennzeichen, kopf);
    var nachrichtenschreiber = new Nachrichtenschreiber(trennzeichen);
    for (var nachricht : nachrichten) {
      schreiber.nachricht(nachricht.kopf(), nachrichtenschreiber.schreiben(nachricht));
    }
    schreiber.abschliessen();
  }
}
