package de.dmnsoftware.edifact.kennung;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import de.dmnsoftware.edifact.EdifactArbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Assume;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;

class PruefzifferEigenschaftenTest {

  @Property
  void aenderungAufUngeraderStelleWirdErkannt(
      @ForAll("malo") MaloId malo,
      @ForAll @IntRange(min = 0, max = 4) int paar,
      @ForAll @IntRange(min = 1, max = 9) int delta) {
    int stelle = 2 * paar;
    Assume.that(stelle > 0 || (malo.id().charAt(0) - '0' + delta) % 10 != 0);

    assertThatIllegalArgumentException()
        .isThrownBy(() -> new MaloId(ersetze(malo.id(), stelle, delta)));
  }

  @Property
  void aenderungDerPruefzifferWirdErkannt(
      @ForAll("malo") MaloId malo, @ForAll @IntRange(min = 1, max = 9) int delta) {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new MaloId(ersetze(malo.id(), 10, delta)));
  }

  @Property
  void aenderungAufGeraderStelleWirdAusserBeiFuenfErkannt(
      @ForAll("malo") MaloId malo,
      @ForAll @IntRange(min = 0, max = 4) int paar,
      @ForAll @IntRange(min = 1, max = 9) int delta) {
    var geaendert = ersetze(malo.id(), 2 * paar + 1, delta);
    if (delta == 5) {
      new MaloId(geaendert);
    } else {
      assertThatIllegalArgumentException().isThrownBy(() -> new MaloId(geaendert));
    }
  }

  @Property
  void bdewCodenummerErkenntAenderungAufUngeraderStelle(
      @ForAll("bdew") MarktpartnerId mpId,
      @ForAll @IntRange(min = 1, max = 6) int paar,
      @ForAll @IntRange(min = 1, max = 9) int delta) {
    var geaendert = ersetze(mpId.id(), 2 * paar, delta);
    Assume.that(paar > 1 || geaendert.charAt(2) != '9');

    assertThatIllegalArgumentException()
        .isThrownBy(() -> new MarktpartnerId(geaendert, Vergabestelle.BDEW))
        .withMessage("MP-ID hat eine falsche Prüfziffer");
  }

  @Property
  void bdewCodenummerVerbietetNeunAufStelleDrei(@ForAll("bdew") MarktpartnerId mpId) {
    var ziffern = mpId.id().substring(0, 2) + "9" + mpId.id().substring(3, 12);

    assertThatIllegalArgumentException()
        .isThrownBy(() -> MarktpartnerId.mitPruefziffer(ziffern, Vergabestelle.BDEW))
        .withMessageContaining("0 bis 8");
  }

  @Property
  void dvgwCodenummerErkenntAenderungAufUngeraderStelle(
      @ForAll("dvgw") MarktpartnerId mpId,
      @ForAll @IntRange(min = 1, max = 6) int paar,
      @ForAll @IntRange(min = 1, max = 9) int delta) {
    assertThatIllegalArgumentException()
        .isThrownBy(
            () -> new MarktpartnerId(ersetze(mpId.id(), 2 * paar, delta), Vergabestelle.DVGW))
        .withMessage("MP-ID hat eine falsche Prüfziffer");
  }

  @Property
  void glnErkenntJedeEinzelneAenderung(
      @ForAll("gln") MarktpartnerId gln,
      @ForAll @IntRange(min = 0, max = 12) int stelle,
      @ForAll @IntRange(min = 1, max = 9) int delta) {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new MarktpartnerId(ersetze(gln.id(), stelle, delta), Vergabestelle.GS1));
  }

  @Provide
  Arbitrary<MaloId> malo() {
    return EdifactArbitraries.malo();
  }

  @Provide
  Arbitrary<MarktpartnerId> bdew() {
    return EdifactArbitraries.marktpartner(Vergabestelle.BDEW);
  }

  @Provide
  Arbitrary<MarktpartnerId> dvgw() {
    return EdifactArbitraries.marktpartner(Vergabestelle.DVGW);
  }

  @Provide
  Arbitrary<MarktpartnerId> gln() {
    return EdifactArbitraries.marktpartner(Vergabestelle.GS1);
  }

  private static String ersetze(String id, int stelle, int delta) {
    var ziffern = id.toCharArray();
    ziffern[stelle] = (char) ('0' + (ziffern[stelle] - '0' + delta) % 10);
    return new String(ziffern);
  }
}
