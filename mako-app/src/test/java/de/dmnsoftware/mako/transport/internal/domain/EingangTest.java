package de.dmnsoftware.mako.transport.internal.domain;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class EingangTest {

  @Test
  void pruefsummeIstSha256AlsKleinesHex() {
    var eingang = Eingang.aus("demo", "test", Instant.EPOCH, "abc".getBytes(US_ASCII));

    assertThat(eingang.sha256())
        .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    assertThat(eingang.groesse()).isEqualTo(3);
  }

  @Test
  void jederEingangBekommtEineEigeneId() {
    var inhalt = new byte[] {1};

    assertThat(Eingang.aus("demo", "test", Instant.EPOCH, inhalt).id())
        .isNotEqualTo(Eingang.aus("demo", "test", Instant.EPOCH, inhalt).id());
  }
}
