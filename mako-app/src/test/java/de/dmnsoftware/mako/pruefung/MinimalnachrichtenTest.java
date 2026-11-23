package de.dmnsoftware.mako.pruefung;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MinimalnachrichtenTest {

  @ParameterizedTest
  @ValueSource(
      ints = {
        55078, 55080, 55002, 55003, 55005, 55006, 55007, 55010, 55017, 55018, 55036, 55037, 55038,
        13017, 13018, 13019, 13025
      })
  void jedeEingangsPidHatEineLesbareNachricht(int pid) throws IOException {
    try (InputStream datei =
            getClass().getResourceAsStream("/pruefung/nachrichten/" + pid + ".edi");
        var leser = new InterchangeLeser(datei)) {
      List<Nachrichtenrohling> rohlinge = new ArrayList<>();
      new Nachrichtensammler(leser).forEachRemaining(rohlinge::add);

      assertThat(leser.kopf().empfaenger().id()).isEqualTo("9900000000011");
      assertThat(rohlinge).singleElement();
      var nachricht = new Nachrichtenleser(leser.trennzeichen()).lesen(rohlinge.getFirst());
      var erwartet = new Pruefidentifikator(pid);
      switch (nachricht) {
        case Utilmd utilmd ->
            assertThat(utilmd.vorgaenge())
                .singleElement()
                .extracting(Utilmd.Vorgang::pruefidentifikator)
                .isEqualTo(erwartet);
        case Mscons mscons -> assertThat(mscons.pruefidentifikator()).isEqualTo(erwartet);
        default -> throw new AssertionError("Unerwarteter Typ " + nachricht);
      }
    }
  }
}
