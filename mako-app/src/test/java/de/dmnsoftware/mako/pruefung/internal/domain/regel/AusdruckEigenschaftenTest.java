package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

class AusdruckEigenschaftenTest {

  private static final int VARIABLEN = 5;
  private static final BedingungsId HINWEIS = new BedingungsId(500);
  private static final Bedingungskatalog VORAUSSETZUNGEN = katalog();

  private static Bedingungskatalog katalog() {
    Map<BedingungsId, Wirkung> wirkungen = new HashMap<>();
    for (int i = 1; i <= VARIABLEN; i++) {
      wirkungen.put(new BedingungsId(i), Wirkung.VORAUSSETZUNG);
    }
    wirkungen.put(HINWEIS, Wirkung.HINWEIS);
    return new Bedingungskatalog(wirkungen, Map.of(), Map.of());
  }

  @Property
  void textformLiestSichZurueck(@ForAll("ausdruck") Bedingungsausdruck ausdruck) {
    assertThat(AusdruckParser.lies(ausdruck.alsText())).isEqualTo(ausdruck);
  }

  @Property
  void kleeneAuswertungGleichDemOrakel(
      @ForAll("waechter") Bedingungsausdruck ausdruck,
      @ForAll("belegung") Map<BedingungsId, Wahrheit> belegung) {
    assertThat(Auswerter.werte(ausdruck, belegung::get)).isEqualTo(orakel(ausdruck, belegung));
  }

  @Property
  void ohneGenauEinesGleichAllenVollstaendigenBelegungen(
      @ForAll("monoton") Bedingungsausdruck ausdruck,
      @ForAll("belegung") Map<BedingungsId, Wahrheit> belegung) {
    Set<Boolean> ergebnisse = new HashSet<>();
    for (var vollstaendig : vervollstaendigt(belegung)) {
      ergebnisse.add(Auswerter.werte(ausdruck, vollstaendig::get) == Wahrheit.WAHR);
    }

    assertThat(Auswerter.werte(ausdruck, belegung::get)).isEqualTo(alsWahrheit(ergebnisse));
  }

  @Property
  void waechterDerNormalformGleichDemBaum(
      @ForAll("waechter") Bedingungsausdruck ausdruck,
      @ForAll("belegung") Map<BedingungsId, Wahrheit> belegung) {
    var form = new Normalisierer(VORAUSSETZUNGEN).normalisiere(ausdruck);

    assertThat(form.art()).isEqualTo(Verknuepfung.EINZIG);
    assertThat(Auswerter.werte(form.einziger().waechter(), belegung::get))
        .isEqualTo(Auswerter.werte(ausdruck, belegung::get));
  }

  @Property
  void hinweiseAendernDieNormalformNicht(@ForAll("waechter") Bedingungsausdruck ausdruck) {
    var normalisierer = new Normalisierer(VORAUSSETZUNGEN);

    assertThat(normalisierer.normalisiere(mitHinweisen(ausdruck)))
        .isEqualTo(normalisierer.normalisiere(ausdruck));
  }

  private static Bedingungsausdruck mitHinweisen(Bedingungsausdruck ausdruck) {
    return switch (ausdruck) {
      case BedingungsId id -> new Folge(List.of(id, HINWEIS));
      case Und(var teile) ->
          new Und(teile.stream().map(AusdruckEigenschaftenTest::mitHinweisen).toList());
      case Oder(var teile) ->
          new Oder(teile.stream().map(AusdruckEigenschaftenTest::mitHinweisen).toList());
      case GenauEines(var teile) ->
          new GenauEines(teile.stream().map(AusdruckEigenschaftenTest::mitHinweisen).toList());
      case Folge(var teile) ->
          new Folge(teile.stream().map(AusdruckEigenschaftenTest::mitHinweisen).toList());
      default -> ausdruck;
    };
  }

  @Provide
  Arbitrary<Bedingungsausdruck> ausdruck() {
    Arbitrary<Bedingungsausdruck> bezug =
        Arbitraries.oneOf(
            Arbitraries.integers().between(1, 9999).map(BedingungsId::new),
            Arbitraries.integers().between(1, 9).map(Zeitbaustein::new),
            Combinators.combine(
                    Arbitraries.integers().between(1, 99),
                    Arbitraries.integers().between(0, 9),
                    Arbitraries.integers().between(0, 9),
                    Arbitraries.of(true, false))
                .as((paket, von, plus, offen) ->
                    new Paketmerkmal(paket, von, offen ? Paketmerkmal.UNBEGRENZT : von + plus)));
    return baum(bezug, true);
  }

  @Provide
  Arbitrary<Bedingungsausdruck> waechter() {
    return baum(variable(), true);
  }

  @Provide
  Arbitrary<Bedingungsausdruck> monoton() {
    return baum(variable(), false);
  }

  @Provide
  Arbitrary<Map<BedingungsId, Wahrheit>> belegung() {
    return Arbitraries.of(Wahrheit.class)
        .list()
        .ofSize(VARIABLEN)
        .map(werte -> {
          Map<BedingungsId, Wahrheit> belegung = new HashMap<>();
          for (int i = 0; i < VARIABLEN; i++) {
            belegung.put(new BedingungsId(i + 1), werte.get(i));
          }
          return belegung;
        });
  }

  private static Arbitrary<Bedingungsausdruck> variable() {
    return Arbitraries.integers().between(1, VARIABLEN).map(BedingungsId::new);
  }

  private static Arbitrary<Bedingungsausdruck> baum(
      Arbitrary<Bedingungsausdruck> blatt, boolean mitGenauEines) {
    return Arbitraries.recursive(
        () -> blatt,
        kind -> {
          var teile = kind.list().ofMinSize(2).ofMaxSize(3);
          var knoten =
              new ArrayList<Arbitrary<Bedingungsausdruck>>(
                  List.of(teile.map(Und::new), teile.map(Oder::new), teile.map(Folge::new)));
          if (mitGenauEines) {
            knoten.add(teile.map(GenauEines::new));
          }
          return Arbitraries.oneOf(knoten);
        },
        0,
        4);
  }

  private static Wahrheit orakel(
      Bedingungsausdruck ausdruck, Map<BedingungsId, Wahrheit> belegung) {
    return alsWahrheit(moeglich(ausdruck, belegung));
  }

  private static Set<Boolean> moeglich(
      Bedingungsausdruck ausdruck, Map<BedingungsId, Wahrheit> belegung) {
    return switch (ausdruck) {
      case BedingungsId id ->
          switch (belegung.get(id)) {
            case WAHR -> Set.of(true);
            case FALSCH -> Set.of(false);
            case UNBEKANNT -> Set.of(true, false);
          };
      case Und(var teile) -> kombiniert(teile, belegung, werte -> !werte.contains(false));
      case Folge(var teile) -> kombiniert(teile, belegung, werte -> !werte.contains(false));
      case Oder(var teile) -> kombiniert(teile, belegung, werte -> werte.contains(true));
      case GenauEines(var teile) ->
          kombiniert(teile, belegung, werte -> werte.stream().filter(wert -> wert).count() == 1);
      case Zeitbaustein _, Paketmerkmal _ -> throw new IllegalArgumentException();
    };
  }

  private static Set<Boolean> kombiniert(
      List<Bedingungsausdruck> teile,
      Map<BedingungsId, Wahrheit> belegung,
      Predicate<List<Boolean>> operator) {
    List<List<Boolean>> kombinationen = List.of(List.of());
    for (var teil : teile) {
      List<List<Boolean>> erweitert = new ArrayList<>();
      for (var bisher : kombinationen) {
        for (var wert : moeglich(teil, belegung)) {
          var neu = new ArrayList<>(bisher);
          neu.add(wert);
          erweitert.add(neu);
        }
      }
      kombinationen = erweitert;
    }
    Set<Boolean> ergebnisse = new HashSet<>();
    kombinationen.forEach(kombination -> ergebnisse.add(operator.test(kombination)));
    return ergebnisse;
  }

  private static List<Map<BedingungsId, Wahrheit>> vervollstaendigt(
      Map<BedingungsId, Wahrheit> belegung) {
    List<Map<BedingungsId, Wahrheit>> vollstaendige = List.of(new HashMap<>(belegung));
    for (var eintrag : belegung.entrySet()) {
      if (eintrag.getValue() != Wahrheit.UNBEKANNT) {
        continue;
      }
      List<Map<BedingungsId, Wahrheit>> erweitert = new ArrayList<>();
      for (var bisher : vollstaendige) {
        for (var wert : List.of(Wahrheit.WAHR, Wahrheit.FALSCH)) {
          var neu = new HashMap<>(bisher);
          neu.put(eintrag.getKey(), wert);
          erweitert.add(neu);
        }
      }
      vollstaendige = erweitert;
    }
    return vollstaendige;
  }

  private static Wahrheit alsWahrheit(Set<Boolean> moeglich) {
    if (moeglich.size() == 2) {
      return Wahrheit.UNBEKANNT;
    }
    return Wahrheit.von(moeglich.contains(true));
  }
}
