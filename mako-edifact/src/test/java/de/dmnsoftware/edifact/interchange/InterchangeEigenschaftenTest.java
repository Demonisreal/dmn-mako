package de.dmnsoftware.edifact.interchange;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.EdifactArbitraries;
import de.dmnsoftware.edifact.EdifactArbitraries.Interchange;
import de.dmnsoftware.edifact.syntax.Segment;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

class InterchangeEigenschaftenTest {

  @Property(tries = 300)
  void schreibenNachLesenErgibtDieselbenBytes(@ForAll("interchanges") Interchange interchange)
      throws IOException {
    var original = schreibe(interchange);

    var leser = new InterchangeLeser(new ByteArrayInputStream(original));
    var neu = new ByteArrayOutputStream();
    var schreiber = new InterchangeSchreiber(neu, leser.trennzeichen(), leser.kopf());
    Nachrichtenkopf kopf = null;
    List<Segment> segmente = new ArrayList<>();
    while (leser.hasNext()) {
      switch (leser.next()) {
        case Ereignis.NachrichtBeginn beginn -> {
          kopf = beginn.kopf();
          segmente.clear();
        }
        case Ereignis.Nutzsegment(var segment, _) -> segmente.add(segment.segment());
        case Ereignis.NachrichtEnde _ -> schreiber.nachricht(kopf, segmente);
        case Ereignis.InterchangeEnde _ -> schreiber.abschliessen();
      }
    }

    assertThat(neu.toByteArray()).isEqualTo(original);
  }

  @Property(tries = 300)
  void sammlerLiefertGeschriebeneNachrichten(@ForAll("interchanges") Interchange interchange)
      throws IOException {
    var leser = new InterchangeLeser(new ByteArrayInputStream(schreibe(interchange)));
    List<EdifactArbitraries.Nachrichtenprobe> gelesen = new ArrayList<>();
    new Nachrichtensammler(leser)
        .forEachRemaining(rohling ->
            gelesen.add(
                new EdifactArbitraries.Nachrichtenprobe(
                    rohling.kopf(), rohling.segmente().stream().map(g -> g.segment()).toList())));

    assertThat(leser.kopf()).isEqualTo(interchange.kopf());
    assertThat(gelesen).isEqualTo(interchange.nachrichten());
  }

  @Provide
  Arbitrary<Interchange> interchanges() {
    return EdifactArbitraries.interchange();
  }

  static byte[] schreibe(Interchange interchange) throws IOException {
    var ausgabe = new ByteArrayOutputStream();
    var schreiber =
        new InterchangeSchreiber(ausgabe, interchange.trennzeichen(), interchange.kopf());
    for (var nachricht : interchange.nachrichten()) {
      schreiber.nachricht(nachricht.kopf(), nachricht.segmente());
    }
    schreiber.abschliessen();
    return ausgabe.toByteArray();
  }
}
