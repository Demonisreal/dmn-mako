package de.dmnsoftware.edifact.nachricht;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.EdifactArbitraries;
import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.InterchangeSchreiber;
import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

class NachrichtEigenschaftenTest {

  @Property(tries = 400)
  void lesenNachSchreibenErgibtDieselbeNachricht(
      @ForAll("trennzeichen") Trennzeichen trennzeichen,
      @ForAll("kopf") Interchangekopf kopf,
      @ForAll("nachrichten") List<Nachricht> nachrichten)
      throws IOException {
    var bytes = schreibe(trennzeichen, kopf, nachrichten);

    var leser = new InterchangeLeser(new ByteArrayInputStream(bytes));
    var nachrichtenleser = new Nachrichtenleser(leser.trennzeichen());
    List<Nachricht> gelesen = new ArrayList<>();
    new Nachrichtensammler(leser)
        .forEachRemaining(rohling -> gelesen.add(nachrichtenleser.lesen(rohling)));

    assertThat(gelesen).isEqualTo(nachrichten);
  }

  @Provide
  Arbitrary<Trennzeichen> trennzeichen() {
    return EdifactArbitraries.trennzeichen();
  }

  @Provide
  Arbitrary<Interchangekopf> kopf() {
    return EdifactArbitraries.interchangekopf();
  }

  @Provide
  Arbitrary<List<Nachricht>> nachrichten() {
    return EdifactArbitraries.nachricht().list().ofMinSize(1).ofMaxSize(3);
  }

  static byte[] schreibe(
      Trennzeichen trennzeichen, Interchangekopf kopf, List<Nachricht> nachrichten)
      throws IOException {
    var ausgabe = new ByteArrayOutputStream();
    var schreiber = new InterchangeSchreiber(ausgabe, trennzeichen, kopf);
    var nachrichtenschreiber = new Nachrichtenschreiber(trennzeichen);
    for (var nachricht : nachrichten) {
      schreiber.nachricht(nachricht.kopf(), nachrichtenschreiber.schreiben(nachricht));
    }
    schreiber.abschliessen();
    return ausgabe.toByteArray();
  }
}
