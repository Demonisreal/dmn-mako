package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.testdaten.Eingangsnachrichten;
import java.util.List;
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
    return Eingangsnachrichten.PRUEFIDENTIFIKATOREN;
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
    assertThat(gepruefte.syntax().befunde()).as("Syntax").isEmpty();
    assertThat(gepruefte.ahb().kopf().verstoesse()).as("Kopf").isEmpty();
    assertThat(gepruefte.ahb().vorfaelle())
        .allSatisfy(ergebnis -> {
          assertThat(ergebnis).isInstanceOf(Vorfallergebnis.Geprueft.class);
          assertThat(((Vorfallergebnis.Geprueft) ergebnis).befund().verstoesse()).isEmpty();
        });
  }
}
