package de.dmnsoftware.mako.plattform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import de.dmnsoftware.kalender.KalenderjahrFehlt;
import de.dmnsoftware.kalender.Werktagskalender;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class WerktagskalenderConfigTest {

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner().withUserConfiguration(WerktagskalenderConfig.class);

  @Test
  void kalenderEnthaeltAlleJahreAusDerBibliothek() {
    runner.run(context -> {
      assertThat(context).hasSingleBean(Werktagskalender.class);
      var kalender = context.getBean(Werktagskalender.class);

      assertThat(kalender.istWerktag(LocalDate.of(2025, 6, 6))).isFalse();
      assertThat(kalender.istWerktag(LocalDate.of(2026, 11, 18))).isFalse();
      assertThat(kalender.istWerktag(LocalDate.of(2027, 11, 1))).isFalse();
      assertThatExceptionOfType(KalenderjahrFehlt.class)
          .isThrownBy(() -> kalender.istWerktag(LocalDate.of(2024, 12, 30)));
    });
  }
}
