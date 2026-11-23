package de.dmnsoftware.mako.pruefung.internal.adapter.regeln;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.pruefung.internal.domain.regel.BedingungsId;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Praedikat;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Wahrheit;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Zeittabelle;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

class ZeittabelleDatenTest {

  private static final Instant ERSTE_UMSTELLUNG = Instant.parse("2000-03-26T01:00:00Z");
  private static final Instant TABELLE_BIS = Instant.parse("2033-03-27T01:00:00Z");

  @Test
  void tabelleDesRegelstandsStimmtMitDerZonenregelUeberein() {
    var tabelle = geladeneTabelle();
    var regeln = ZoneId.of("Europe/Berlin").getRules();
    List<Zeittabelle.Abschnitt> erwartet = new ArrayList<>();
    var beginn = ERSTE_UMSTELLUNG;
    while (beginn.isBefore(TABELLE_BIS)) {
      var ende = regeln.nextTransition(beginn).getInstant();
      erwartet.add(new Zeittabelle.Abschnitt(beginn, ende, regeln.isDaylightSavings(beginn)));
      beginn = ende;
    }

    assertThat(tabelle.abschnitte()).hasSize(66).isEqualTo(erwartet);
  }

  @Test
  void ausserhalbDerTabelleIstDieZeitUnbekannt() {
    var tabelle = geladeneTabelle();

    assertThat(tabelle.sommerzeit(ERSTE_UMSTELLUNG.minusSeconds(1))).isEqualTo(Wahrheit.UNBEKANNT);
    assertThat(tabelle.sommerzeit(ERSTE_UMSTELLUNG)).isEqualTo(Wahrheit.WAHR);
    assertThat(tabelle.sommerzeit(TABELLE_BIS.minusSeconds(1))).isEqualTo(Wahrheit.FALSCH);
    assertThat(tabelle.sommerzeit(TABELLE_BIS)).isEqualTo(Wahrheit.UNBEKANNT);
  }

  private static Zeittabelle geladeneTabelle() {
    var version =
        new YamlRegelwerkLader(new PathMatchingResourcePatternResolver())
            .lade(List.of("classpath*:regeln/"))
            .versionen()
            .getFirst();
    var praedikat =
        version.regeln("UTILMD").orElseThrow().bedingungen().get(new BedingungsId(490)).praedikat();
    return ((Praedikat.Zeitzone) praedikat.orElseThrow()).tabelle();
  }
}
