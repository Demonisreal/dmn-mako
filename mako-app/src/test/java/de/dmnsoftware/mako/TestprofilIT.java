package de.dmnsoftware.mako;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

@MakoIT
class TestprofilIT {

  private final Environment umgebung;

  @Autowired
  TestprofilIT(Environment umgebung) {
    this.umgebung = umgebung;
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"mako.fristen.takt", "mako.ereignisse.neuzustellung.takt", "mako.transport.takt"})
  void taktLaeuftImTestNichtVonSelbst(String takt) {
    assertThat(umgebung.getRequiredProperty(takt, Duration.class))
        .isGreaterThanOrEqualTo(Duration.ofHours(1));
  }
}
