package de.dmnsoftware.mako.messwerte.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import de.dmnsoftware.mako.messwerte.Testuhr;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.batch.infrastructure.support.transaction.ResourcelessTransactionManager;
import org.springframework.dao.CannotAcquireLockException;

class PartitionspflegeTest {

  private final Testlager lager = new Testlager();
  private final Partitionspflege pflege =
      new Partitionspflege(
          lager,
          new ResourcelessTransactionManager(),
          LieferungsverarbeitungTest.REGELN,
          new Testuhr(LieferungsverarbeitungTest.JETZT));

  @Test
  void fensterReichtVomMonatVor36BisZumMonatIn3Monaten() {
    assertThat(pflege.imFenster(YearMonth.of(2023, 10))).isFalse();
    assertThat(pflege.imFenster(YearMonth.of(2023, 11))).isTrue();
    assertThat(pflege.imFenster(YearMonth.of(2027, 2))).isTrue();
    assertThat(pflege.imFenster(YearMonth.of(2027, 3))).isFalse();
  }

  @Test
  void pflegeLegtDasFensterAnUndKenntDanachJedenMonat() {
    assertThat(pflege.pflegen()).isEqualTo(40);
    assertThat(pflege.pflegen()).isZero();

    assertThat(pflege.vorhanden(YearMonth.of(2023, 11))).isTrue();
    assertThat(pflege.vorhanden(YearMonth.of(2027, 3))).isFalse();
  }

  @Test
  void unbekannterMonatWirdEinmalNachgelesen() {
    assertThat(pflege.vorhanden(YearMonth.of(2026, 11))).isFalse();

    lager.anlegen(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));

    assertThat(pflege.vorhanden(YearMonth.of(2026, 11))).isTrue();
  }

  @Test
  void belegteSperreBeimAnstossenIstKeinFehler() {
    var gesperrt =
        new Partitionspflege(
            new Partitionen() {
              @Override
              public int anlegen(LocalDate von, LocalDate bis) {
                throw new CannotAcquireLockException("lock timeout");
              }

              @Override
              public Set<YearMonth> vorhanden() {
                return Set.of();
              }
            },
            new ResourcelessTransactionManager(),
            LieferungsverarbeitungTest.REGELN,
            new Testuhr(LieferungsverarbeitungTest.JETZT));

    assertThatCode(gesperrt::anstossen).doesNotThrowAnyException();
    pflege.anstossen();
    assertThat(lager.partitionen).hasSize(40);
  }
}
