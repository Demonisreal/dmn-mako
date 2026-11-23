package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.testdaten.Eingangsnachrichten;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Pruefbarkeit;
import java.util.List;
import java.util.stream.Stream;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class GueltigeNachrichtenTest {

  @ParameterizedTest
  @MethodSource("pids")
  void minimalnachrichtIstFehlerfrei(int pid) {
    pruefeFehlerfrei(Pruefumgebung.pruefe(Pruefumgebung.minimalnachricht(pid)));
  }

  static List<Integer> pids() {
    return Stream.concat(Eingangsnachrichten.PRUEFIDENTIFIKATOREN.stream(), Stream.of(55016))
        .distinct()
        .toList();
  }

  @Property
  void erzeugteGueltigeNachrichtIstFehlerfrei(@ForAll("pid") int pid, @ForAll("saat") long saat) {
    var rohling = Pruefumgebung.rohling(Pruefumgebung.gueltig(pid, saat), saat);

    pruefeFehlerfrei(Pruefumgebung.pruefe(rohling));
  }

  @Provide
  Arbitrary<Integer> pid() {
    return Arbitraries.of(Eingangsnachrichten.PRUEFIDENTIFIKATOREN);
  }

  @Provide
  Arbitrary<Long> saat() {
    return Arbitraries.longs();
  }

  private static void pruefeFehlerfrei(Pruefumgebung.Gepruefte gepruefte) {
    var pid = Huelleneintrag.von(gepruefte.rohling()).pruefidentifikator().orElseThrow();
    var regeln =
        Pruefumgebung.VERSION.regeln(gepruefte.rohling().kopf().kennung().typ()).orElseThrow();
    assertThat(gepruefte.syntax().befunde()).as("Syntax").isEmpty();
    assertThat(gepruefte.ahb().kopf().verstoesse()).as("Kopf").isEmpty();
    assertThat(gepruefte.ahb().vorfaelle())
        .isNotEmpty()
        .allSatisfy(ergebnis -> {
          assertThat(ergebnis.vorfall().pruefidentifikator()).contains(pid);
          assertThat(ergebnis).isInstanceOf(Vorfallergebnis.Geprueft.class);
          var befund = ((Vorfallergebnis.Geprueft) ergebnis).befund();
          assertThat(befund.verstoesse()).isEmpty();
          assertThat(
                  Stream.concat(
                      befund.nichtGeprueft().stream(),
                      gepruefte.ahb().kopf().nichtGeprueft().stream()))
              .as("maschinell prüfbare Bedingungen bleiben nicht offen")
              .allSatisfy(offen ->
                  assertThat(
                          regeln.bedingungen().get(offen.bedingung().orElseThrow()).pruefbarkeit())
                      .isNotEqualTo(Pruefbarkeit.JA));
        });
  }
}
