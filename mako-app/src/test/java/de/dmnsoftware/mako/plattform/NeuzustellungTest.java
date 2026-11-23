package de.dmnsoftware.mako.plattform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.modulith.events.AbandonPolicy;
import org.springframework.modulith.events.AbandonPolicy.Decision;
import org.springframework.modulith.events.EventPublication;
import org.springframework.modulith.events.FailedEventPublications;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.modulith.events.core.PublicationTargetIdentifier;
import org.springframework.modulith.events.core.TargetEventPublication;

class NeuzustellungTest {

  private final List<ResubmissionOptions> zustellungen = new ArrayList<>();
  private final List<String> gesichert = new ArrayList<>();
  private final SimpleMeterRegistry messwerte = new SimpleMeterRegistry();
  private final Neuzustellung neuzustellung =
      new Neuzustellung(
          new Aufzeichnung(),
          (publikation, versuche) -> gesichert.add(publikation + " " + versuche),
          new Neuzustellung.Einstellungen(Duration.ofMinutes(1), Duration.ofMinutes(2), 3),
          messwerte);

  @ParameterizedTest
  @CsvSource({"0, DEFAULT", "1, DEFAULT", "2, ABANDON", "7, ABANDON"})
  void derLetzteErlaubteVersuchGibtAuf(int bisherGescheitert, Decision entscheidung) {
    assertThat(neuzustellung.shouldAbandon(new Publikation(bisherGescheitert)))
        .isEqualTo(entscheidung);
  }

  @Test
  void zaehlerTraegtKlasseUndMethodeDesListeners() {
    var ziel =
        TargetEventPublication.of(
            "Ereignis",
            PublicationTargetIdentifier.of(
                "de.dmnsoftware.mako.edifact.internal.application.InterchangeEinlesen.einlesen"
                    + "(de.dmnsoftware.mako.transport.api.DateiEmpfangen)"));
    var nachEinemVersuch =
        new Neuzustellung(
            new Aufzeichnung(),
            (publikation, versuche) -> gesichert.add(publikation + " " + versuche),
            new Neuzustellung.Einstellungen(Duration.ofMinutes(1), Duration.ofMinutes(2), 1),
            messwerte);

    nachEinemVersuch.shouldAbandon(ziel);

    assertThat(zaehlerstand("InterchangeEinlesen.einlesen")).isEqualTo(1);
  }

  @Test
  void sichertDasEreignisNurBeimAufgeben() {
    neuzustellung.shouldAbandon(new Publikation(1));
    neuzustellung.shouldAbandon(new Publikation(2));

    assertThat(gesichert).containsExactly(new UUID(0, 2) + " 3");
  }

  @ParameterizedTest
  @CsvSource({"einlesen, einlesen", "einlesen(de.x.Datei), einlesen(de.x.Datei)"})
  void kennungOhnePunktZaehltGanz(String kennung, String listener) {
    var ziel = TargetEventPublication.of("Ereignis", PublicationTargetIdentifier.of(kennung));
    var nachEinemVersuch =
        new Neuzustellung(
            new Aufzeichnung(),
            (publikation, versuche) -> gesichert.add(publikation + " " + versuche),
            new Neuzustellung.Einstellungen(Duration.ofMinutes(1), Duration.ofMinutes(2), 1),
            messwerte);

    nachEinemVersuch.shouldAbandon(ziel);

    assertThat(zaehlerstand(listener)).isEqualTo(1);
  }

  @Test
  void ohneListenerkennungZaehltDerEreignistyp() {
    neuzustellung.shouldAbandon(new Publikation(1));
    neuzustellung.shouldAbandon(new Publikation(2));

    assertThat(zaehlerstand("String")).isEqualTo(1);
  }

  private double zaehlerstand(String listener) {
    return messwerte.get("mako.ereignisse.aufgegeben").tag("listener", listener).counter().count();
  }

  @Test
  void stelltNurGescheiterteNachDerWartezeitZu() {
    neuzustellung.zustellen();

    assertThat(zustellungen)
        .singleElement()
        .extracting(ResubmissionOptions::getMinAge)
        .isEqualTo(Duration.ofMinutes(2));
  }

  @Test
  void mindestensEinVersuch() {
    assertThatIllegalArgumentException()
        .isThrownBy(
            () -> new Neuzustellung.Einstellungen(Duration.ofMinutes(1), Duration.ofMinutes(2), 0));
  }

  private final class Aufzeichnung implements FailedEventPublications {

    @Override
    public void resubmit(ResubmissionOptions optionen) {
      zustellungen.add(optionen);
    }

    @Override
    public void applyAbandonPolicy() {
      throw new UnsupportedOperationException();
    }

    @Override
    public void applyAbandonPolicy(AbandonPolicy regel) {
      throw new UnsupportedOperationException();
    }
  }

  private record Publikation(int versuche) implements EventPublication {

    @Override
    public UUID getIdentifier() {
      return new UUID(0, versuche);
    }

    @Override
    public Object getEvent() {
      return "Ereignis";
    }

    @Override
    public Instant getPublicationDate() {
      return Instant.EPOCH;
    }

    @Override
    public Optional<Instant> getCompletionDate() {
      return Optional.empty();
    }

    @Override
    public Status getStatus() {
      return Status.FAILED;
    }

    @Override
    public Instant getLastResubmissionDate() {
      return Instant.EPOCH;
    }

    @Override
    public int getCompletionAttempts() {
      return versuche;
    }
  }
}
