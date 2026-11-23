package de.dmnsoftware.mako.messwerte.internal.domain.wert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import de.dmnsoftware.edifact.nachricht.Mscons;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class MesswertstatusTest {

  @ParameterizedTest
  @CsvSource({
    "WAHRER_WERT, WAHR",
    "ERSATZWERT, ERSATZWERT",
    "VORLAEUFIGER_WERT, VORLAEUFIG",
    "LIEFERSCHEINWERT, LIEFERSCHEIN"
  })
  void empfangenerStatusWirdAbgebildet(Mscons.Messwertstatus empfangen, Messwertstatus status) {
    assertThat(Messwertstatus.aus(empfangen)).contains(status);
  }

  @ParameterizedTest
  @EnumSource(
      value = Mscons.Messwertstatus.class,
      names = {"WAHRER_WERT", "ERSATZWERT", "VORLAEUFIGER_WERT", "LIEFERSCHEINWERT"},
      mode = EnumSource.Mode.EXCLUDE)
  void andereStatusHabenKeineAbbildung(Mscons.Messwertstatus empfangen) {
    assertThat(Messwertstatus.aus(empfangen)).isEmpty();
  }

  @ParameterizedTest
  @EnumSource(Messwertstatus.class)
  void codeFuehrtZurueckZumStatus(Messwertstatus status) {
    assertThat(Messwertstatus.ausCode(status.code())).isEqualTo(status);
  }

  @Test
  void codesSindEinsBisVierWieImCheckDerTabelle() {
    assertThat(Arrays.stream(Messwertstatus.values()).map(Messwertstatus::code))
        .containsExactly((short) 1, (short) 2, (short) 3, (short) 4);
    assertThatIllegalArgumentException().isThrownBy(() -> Messwertstatus.ausCode((short) 5));
  }
}
