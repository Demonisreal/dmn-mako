package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.Test;

class GrosseNachrichtPruefenTest {

  private static final DateTimeFormatter ZEIT =
      DateTimeFormatter.ofPattern("uuuuMMddHHmm").withZone(ZoneOffset.UTC);

  @Test
  void lastgangMitDreissigtausendSegmentenIstInFuenfSekundenGeprueft() {
    var rohling = Pruefumgebung.rohling(lastgang(9_999).getBytes(StandardCharsets.ISO_8859_1));

    var geprueft =
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> Pruefumgebung.pruefe(rohling));

    assertThat(rohling.segmente()).hasSizeGreaterThan(30_000);
    assertThat(geprueft.syntax().befunde()).isEmpty();
    assertThat(geprueft.ahb().vorfaelle())
        .singleElement()
        .isInstanceOfSatisfying(
            Vorfallergebnis.Geprueft.class,
            vorfall -> assertThat(vorfall.befund().verstoesse()).isEmpty());
  }

  private static String lastgang(int werte) {
    var beginn = Instant.parse("2026-06-01T00:00:00Z");
    var text =
        new StringBuilder(
            """
            UNB+UNOC:3+9900000000037:500+9900000000011:500+261005:0915+MK13025++TL'
            UNH+1+MSCONS:D:04B:UN:2.5'
            BGM+Z48+D13025+9'
            DTM+137:202610050915?+00:303'
            RFF+Z13:13025'
            NAD+MS+9900000000037::293'
            NAD+MR+9900000000011::293'
            UNS+D'
            NAD+DP'
            LOC+172+51238696781'
            """);
    zeitraum(text, beginn, beginn.plusSeconds(900L * werte));
    text.append("LIN+1'\nPIA+5+1-1?:1.29.0:SRW'\n");
    for (int i = 0; i < werte; i++) {
      var von = beginn.plusSeconds(900L * i);
      text.append("QTY+220:1.5'\n");
      zeitraum(text, von, von.plusSeconds(900));
    }
    return text.append("UNT+").append(14 + werte * 3).append("+1'\nUNZ+1+MK13025'\n").toString();
  }

  private static void zeitraum(StringBuilder text, Instant von, Instant bis) {
    text.append("DTM+163:").append(ZEIT.format(von)).append("?+00:303'\n");
    text.append("DTM+164:").append(ZEIT.format(bis)).append("?+00:303'\n");
  }
}
