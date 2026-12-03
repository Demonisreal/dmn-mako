package de.dmnsoftware.mako.prozesse;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.MakoIT;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Kundenart;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Wechselgrund;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsentscheidung;
import de.dmnsoftware.mako.prozesse.internal.domain.nachricht.Anmeldungsbau;
import de.dmnsoftware.mako.prozesse.internal.domain.nachricht.Beendigungsantwortbau;
import de.dmnsoftware.mako.prozesse.internal.domain.nachricht.Briefkopf;
import de.dmnsoftware.mako.pruefung.api.Ausgangsbefund;
import de.dmnsoftware.mako.pruefung.api.Ausgangspruefung;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@MakoIT
class AusgangsnachrichtenIT {

  private static final Briefkopf KOPF =
      new Briefkopf(
          new MarktpartnerId("9900000000011", Vergabestelle.BDEW),
          new MarktpartnerId("9900000000029", Vergabestelle.BDEW),
          "D1",
          Instant.parse("2026-10-05T09:15:00Z"));
  private static final MaloId MALO = MaloId.mitPruefziffer("5123869678");

  @TestConfiguration(proxyBeanMethods = false)
  static class Uhr {

    @Bean
    @Primary
    Clock feste() {
      return Clock.fixed(Instant.parse("2026-10-05T09:15:00Z"), ZoneOffset.UTC);
    }
  }

  private final Ausgangspruefung pruefung;

  @Autowired
  AusgangsnachrichtenIT(Ausgangspruefung pruefung) {
    this.pruefung = pruefung;
  }

  static Stream<Utilmd> nachrichten() {
    return Stream.concat(
        Stream.of(Wechselgrund.values())
            .flatMap(grund ->
                Stream.of(Kundenart.values())
                    .map(kundenart ->
                        Anmeldungsbau.bauen(
                            KOPF,
                            "V1",
                            MALO,
                            LocalDate.of(2026, 11, 1),
                            grund,
                            kundenart,
                            Testnachrichten.KUNDE,
                            Testnachrichten.ANSCHRIFT,
                            Testnachrichten.BILANZKREIS))),
        Stream.concat(
            Stream.of(
                Anmeldungsbau.bauen(
                    KOPF,
                    "V3",
                    MALO,
                    LocalDate.of(2026, 11, 1),
                    Wechselgrund.WECHSEL,
                    Kundenart.KEIN_HAUSHALT,
                    new Utilmd.Name(List.of("Muster Metallbau GmbH"), "Z02"),
                    Testnachrichten.ANSCHRIFT,
                    Testnachrichten.BILANZKREIS)),
            Stream.of(
                    new Beendigungsentscheidung.Zustimmung("A36", LocalDate.of(2026, 11, 1)),
                    new Beendigungsentscheidung.Widerspruch("A35"),
                    new Beendigungsentscheidung.Widerspruch("A43"))
                .map(entscheidung ->
                    Beendigungsantwortbau.bauen(KOPF, "V2", MALO, "NB-1", "E03", entscheidung))));
  }

  @ParameterizedTest
  @MethodSource("nachrichten")
  void gebauteNachrichtBestehtDieAusgangspruefung(Utilmd utilmd) {
    assertThat(pruefung.pruefe(KOPF.absender().id(), utilmd))
        .isInstanceOf(Ausgangsbefund.Fehlerfrei.class);
  }
}
