package de.dmnsoftware.mako.messwerte.internal.domain.version;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Messwertstatus;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.Tuple;
import net.jqwik.api.Tuple.Tuple2;

class VersionsstandEigenschaftenTest {

  private static final Instant BEGINN = Instant.parse("2026-11-21T23:00:00Z");
  private static final Instant ERSTE_VERSION = Instant.parse("2026-11-22T08:00:00Z");

  private record Ablauf(Optional<Wertversion> aktuell, int abweisungen, int befunde) {}

  @Property
  void zulaessigeFolgenEndenInJederReihenfolgeImSelbenStand(
      @ForAll("zulaessigeFolgen") Tuple2<List<Messwertstatus>, List<Integer>> folge) {
    var inVersionsreihenfolge =
        ablauf(folge.get1(), IntStream.range(0, folge.get1().size()).boxed().toList());
    var eingetroffen = ablauf(folge.get1(), folge.get2());

    assertThat(eingetroffen.aktuell()).isEqualTo(inVersionsreihenfolge.aktuell());
    assertThat(eingetroffen.abweisungen()).isZero();
  }

  @Property
  void unzulaessigeWechselBleibenInKeinerReihenfolgeUnbemerkt(
      @ForAll("folgenMitUnzulaessigemWechsel") Tuple2<List<Messwertstatus>, List<Integer>> folge) {
    var eingetroffen = ablauf(folge.get1(), folge.get2());

    assertThat(eingetroffen.abweisungen() + eingetroffen.befunde()).isPositive();
  }

  @Provide
  Arbitrary<Tuple2<List<Messwertstatus>, List<Integer>>> zulaessigeFolgen() {
    var ohneVorlaeufig =
        Arbitraries.of(Messwertstatus.WAHR, Messwertstatus.ERSATZWERT, Messwertstatus.LIEFERSCHEIN);
    return Arbitraries.of(Messwertstatus.values())
        .flatMap(erster ->
            ohneVorlaeufig
                .list()
                .ofMaxSize(5)
                .map(rest -> {
                  var folge = new ArrayList<Messwertstatus>();
                  folge.add(erster);
                  folge.addAll(rest);
                  return List.copyOf(folge);
                }))
        .flatMap(VersionsstandEigenschaftenTest::mitReihenfolge);
  }

  @Provide
  Arbitrary<Tuple2<List<Messwertstatus>, List<Integer>>> folgenMitUnzulaessigemWechsel() {
    return Arbitraries.of(Messwertstatus.values())
        .list()
        .ofMinSize(2)
        .ofMaxSize(6)
        .filter(folge -> folge.subList(1, folge.size()).contains(Messwertstatus.VORLAEUFIG))
        .flatMap(VersionsstandEigenschaftenTest::mitReihenfolge);
  }

  private static Arbitrary<Tuple2<List<Messwertstatus>, List<Integer>>> mitReihenfolge(
      List<Messwertstatus> folge) {
    var indizes = IntStream.range(0, folge.size()).boxed().toList();
    return Arbitraries.shuffle(indizes).map(reihenfolge -> Tuple.of(folge, reihenfolge));
  }

  private static Ablauf ablauf(List<Messwertstatus> folge, List<Integer> reihenfolge) {
    var gespeichert = new ArrayList<Wertversion>();
    int abweisungen = 0;
    int befunde = 0;
    for (int i : reihenfolge) {
      var version = ERSTE_VERSION.plus(Duration.ofHours(i));
      var wert = new Viertelstundenwert(BEGINN, folge.get(i), BigDecimal.valueOf(i), List.of());
      var entscheidung = new Versionsstand(gespeichert).entscheiden(version, List.of(wert));
      switch (entscheidung) {
        case Versionsentscheidung.Neu neu -> gespeichert.add(gespeichert(i, version, wert));
        case Versionsentscheidung.Korrektur korrektur ->
            gespeichert.add(gespeichert(i, version, wert));
        case Versionsentscheidung.VerspaeteteVersion verspaetet -> {
          gespeichert.add(gespeichert(i, version, wert));
          befunde += verspaetet.nachtraeglichUnzulaessig().size();
        }
        case Versionsentscheidung.Unzulaessig unzulaessig -> abweisungen++;
        case Versionsentscheidung.Dublette dublette -> fail("Dublette bei verschiedenen Versionen");
        case Versionsentscheidung.Widerspruch widerspruch ->
            fail("Widerspruch bei verschiedenen Versionen");
      }
    }
    return new Ablauf(new Versionsstand(gespeichert).aktuell(BEGINN), abweisungen, befunde);
  }

  private static Wertversion gespeichert(int i, Instant version, Viertelstundenwert wert) {
    return new Wertversion(wert.beginn(), version, wert.status(), wert.wert(), i, new UUID(0, i));
  }
}
