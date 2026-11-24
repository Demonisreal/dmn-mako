package de.dmnsoftware.mako.prozesse.internal.adapter.kafka;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.prozesse.api.VorgangAbgeschlossen;
import de.dmnsoftware.mako.prozesse.api.Vorgangsart;
import de.dmnsoftware.mako.prozesse.api.Vorgangsergebnis;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class VorgangsereignisseVertragTest {

  private static final JsonMapper JSON = JsonMapper.builder().build();

  static Stream<Arguments> beispiele() {
    return Stream.of(
        Arguments.of("vorgang-gestartet.json", Vorgangsbeispiele.GESTARTET),
        Arguments.of("vorgang-abgeschlossen.json", Vorgangsbeispiele.ABGESCHLOSSEN));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("beispiele")
  void ereignisEntsprichtDemEingechecktenVertrag(String datei, Object ereignis) {
    JsonNode serialisiert = JSON.valueToTree(ereignis);

    assertThat(serialisiert).isEqualTo(vertrag(datei));
  }

  @Test
  void ohneGrundcodeStehtNull() {
    var ohneCode =
        new VorgangAbgeschlossen(
            UUID.randomUUID(),
            "9900000000011",
            UUID.randomUUID(),
            Vorgangsart.LIEFERENDE,
            "51238696781",
            Vorgangsergebnis.ABGESCHLOSSEN,
            Optional.empty(),
            Vorgangsbeispiele.ABGESCHLOSSEN.zeitpunkt());

    JsonNode serialisiert = JSON.valueToTree(ohneCode);

    assertThat(serialisiert.get("grundcode").isNull()).isTrue();
  }

  static JsonNode vertrag(String datei) {
    try (var inhalt =
        VorgangsereignisseVertragTest.class.getResourceAsStream("/prozesse/ereignisse/" + datei)) {
      return JSON.readTree(inhalt);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
