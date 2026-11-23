package de.dmnsoftware.edifact.kennung;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MarktpartnerIdTest {

  @Test
  void bdewCodenummerMitLokWaggon() {
    var id = MarktpartnerId.mitPruefziffer("990000000000", Vergabestelle.BDEW);

    assertThat(id.id()).isEqualTo("9900000000003");
    assertThat(id.vergabestelle().unbCode()).isEqualTo("500");
    assertThat(id.vergabestelle().nadCode()).isEqualTo("293");
  }

  @Test
  void codenummerAusDemUtilmdMig() {
    assertThat(new MarktpartnerId("9900259000002", Vergabestelle.BDEW).id())
        .isEqualTo(MarktpartnerId.mitPruefziffer("990025900000", Vergabestelle.BDEW).id());
  }

  @Test
  void dvgwCodenummerMitLokWaggon() {
    assertThat(MarktpartnerId.mitPruefziffer("980000000000", Vergabestelle.DVGW).id())
        .isEqualTo("9800000000005");
  }

  @Test
  void glnNachGs1() {
    assertThat(Pruefziffernverfahren.GS1.pruefziffer("629104150021")).isEqualTo(3);
    assertThat(new MarktpartnerId("6291041500213", Vergabestelle.GS1).vergabestelle())
        .isEqualTo(Vergabestelle.GS1);
  }

  @Test
  void glnMitLokWaggonPruefzifferFaelltAuf() {
    var lokWaggon = Pruefziffernverfahren.LOK_WAGGON.pruefziffer("629104150021");

    assertThat(lokWaggon).isNotEqualTo(3);
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new MarktpartnerId("629104150021" + lokWaggon, Vergabestelle.GS1));
  }

  @ParameterizedTest
  @CsvSource({
    "9900000000004, BDEW, Prüfziffer",
    "9990000000004, BDEW, 0 bis 8",
    "9800000000005, BDEW, mit 99",
    "9900000000003, DVGW, mit 98",
    "990000000000, BDEW, 13 Ziffern",
    "99000000000O3, BDEW, 13 Ziffern"
  })
  void ungueltigeCodenummern(String id, Vergabestelle stelle, String grund) {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new MarktpartnerId(id, stelle))
        .withMessageContaining(grund)
        .withMessageNotContaining(id);
  }

  @Test
  void qualifierAusUnbUndNad() {
    assertThat(Vergabestelle.ausUnbCode("14")).isEqualTo(Vergabestelle.GS1);
    assertThat(Vergabestelle.ausUnbCode("502")).isEqualTo(Vergabestelle.DVGW);
    assertThat(Vergabestelle.ausNadCode("293")).isEqualTo(Vergabestelle.BDEW);
    assertThat(Vergabestelle.ausNadCode("332")).isEqualTo(Vergabestelle.DVGW);
    assertThatIllegalArgumentException().isThrownBy(() -> Vergabestelle.ausUnbCode("293"));
    assertThatIllegalArgumentException().isThrownBy(() -> Vergabestelle.ausNadCode("500"));
  }
}
