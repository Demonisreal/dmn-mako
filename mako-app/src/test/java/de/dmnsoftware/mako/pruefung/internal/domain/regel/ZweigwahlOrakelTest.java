package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.pruefung.internal.adapter.regeln.YamlRegelwerkLader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Assume;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

class ZweigwahlOrakelTest {

  private static final int VARIABLEN = 6;

  private record Lage(boolean greift, boolean erfuellt) {}

  @Property
  void gemischteAusdrueckeWaehlenWieDerBaum(
      @ForAll("gemischt") Bedingungsausdruck ausdruck, @ForAll("werte") List<Boolean> werte) {
    var katalog = gemischterKatalog();
    Normalform form;
    try {
      form = new Normalisierer(katalog).normalisiere(ausdruck);
    } catch (Ausdrucksfehler e) {
      Assume.that(false);
      return;
    }
    Map<BedingungsId, Boolean> belegung = new HashMap<>();
    for (int i = 0; i < VARIABLEN * 2; i++) {
      belegung.put(new BedingungsId(i + 1), werte.get(i));
    }
    var orakel = orakel(ausdruck, katalog, belegung);
    Assume.that(orakel != null);

    assertThat(lage(form, belegung)).as(ausdruck.alsText()).isEqualTo(orakel);
  }

  @Test
  void echteAusdrueckeWaehlenWieDerBaum() {
    var version =
        new YamlRegelwerkLader(new PathMatchingResourcePatternResolver())
            .lade(List.of("classpath*:regeln/"))
            .versionen()
            .getFirst();
    int geprueft = 0;
    List<String> abweichungen = new ArrayList<>();
    for (var typ : List.of("UTILMD", "MSCONS")) {
      var regeln = version.regeln(typ).orElseThrow();
      Set<String> ausdruecke = new LinkedHashSet<>();
      for (var schablone : regeln.schablonen().values()) {
        schablone
            .gruppen()
            .forEach(
                gruppe -> gruppe.status().forEach(angabe -> ausdruecke.add(angabe.ausdruck())));
        for (var segment : schablone.segmente()) {
          segment.status().forEach(angabe -> ausdruecke.add(angabe.ausdruck()));
          for (var element : segment.elemente()) {
            element.operanden().forEach(angabe -> ausdruecke.add(angabe.ausdruck()));
            element.codes().forEach(code -> ausdruecke.add(code.angabe().ausdruck()));
          }
        }
      }
      for (var text : ausdruecke) {
        if (text.isEmpty()) {
          continue;
        }
        var baum = AusdruckParser.lies(text);
        var ids = new ArrayList<BedingungsId>();
        if (!nurBedingungen(baum, regeln.katalog(), ids) || ids.size() > 10) {
          continue;
        }
        var form = new Normalisierer(regeln.katalog()).normalisiere(baum);
        for (int maske = 0; maske < 1 << ids.size(); maske++) {
          Map<BedingungsId, Boolean> belegung = new HashMap<>();
          for (int i = 0; i < ids.size(); i++) {
            belegung.put(ids.get(i), (maske >> i & 1) == 1);
          }
          var orakel = orakel(baum, regeln.katalog(), belegung);
          if (orakel == null) {
            continue;
          }
          geprueft++;
          if (!lage(form, belegung).equals(orakel)) {
            abweichungen.add(text + " bei " + belegung);
          }
        }
      }
    }
    assertThat(geprueft).isGreaterThan(500);
    assertThat(abweichungen).isEmpty();
  }

  private static Lage lage(Normalform form, Map<BedingungsId, Boolean> belegung) {
    var wahl =
        Auswerter.waehle(
            form,
            id -> Wahrheit.von(belegung.get(id)),
            anforderung ->
                anforderung instanceof Anforderung.Bedingung(var id)
                    ? Wahrheit.von(belegung.get(id))
                    : Wahrheit.UNBEKANNT);
    return switch (wahl) {
      case Zweigwahl.GreiftNicht _ -> new Lage(false, true);
      case Zweigwahl.Erfuellt _ -> new Lage(true, true);
      case Zweigwahl.Verletzt _ -> new Lage(true, false);
      case Zweigwahl.Offen _ -> null;
    };
  }

  private static Lage orakel(
      Bedingungsausdruck ausdruck, Bedingungskatalog katalog, Map<BedingungsId, Boolean> belegung) {
    return switch (ausdruck) {
      case BedingungsId id ->
          switch (katalog.wirkung(id)) {
            case VORAUSSETZUNG -> new Lage(belegung.get(id), true);
            case ANFORDERUNG -> new Lage(true, belegung.get(id));
            case HINWEIS -> new Lage(true, true);
            case BEDINGTE_ANFORDERUNG -> null;
          };
      case Und(var teile) -> alle(teile, katalog, belegung);
      case Folge(var teile) -> alle(teile, katalog, belegung);
      case Oder(var teile) -> {
        var lagen = lagen(teile, katalog, belegung);
        if (lagen == null) {
          yield null;
        }
        var greifend = lagen.stream().filter(Lage::greift).toList();
        yield lagen.isEmpty()
            ? new Lage(true, true)
            : greifend.isEmpty()
                ? new Lage(false, true)
                : new Lage(true, greifend.stream().anyMatch(Lage::erfuellt));
      }
      case GenauEines(var teile) -> {
        var lagen = lagen(teile, katalog, belegung);
        if (lagen == null) {
          yield null;
        }
        if (lagen.isEmpty()) {
          yield new Lage(true, true);
        }
        boolean nurWaechter =
            teile.stream().allMatch(teil -> nurWirkung(teil, katalog, Wirkung.VORAUSSETZUNG));
        boolean nurForderung =
            teile.stream().allMatch(teil -> nurWirkung(teil, katalog, Wirkung.ANFORDERUNG));
        if (nurWaechter) {
          yield new Lage(lagen.stream().filter(Lage::greift).count() == 1, true);
        }
        if (nurForderung) {
          yield new Lage(true, lagen.stream().filter(Lage::erfuellt).count() == 1);
        }
        yield null;
      }
      default -> null;
    };
  }

  private static Lage alle(
      List<Bedingungsausdruck> teile,
      Bedingungskatalog katalog,
      Map<BedingungsId, Boolean> belegung) {
    var lagen = lagen(teile, katalog, belegung);
    if (lagen == null) {
      return null;
    }
    boolean greift = lagen.stream().allMatch(Lage::greift);
    return new Lage(greift, !greift || lagen.stream().allMatch(Lage::erfuellt));
  }

  private static List<Lage> lagen(
      List<Bedingungsausdruck> teile,
      Bedingungskatalog katalog,
      Map<BedingungsId, Boolean> belegung) {
    List<Lage> lagen = new ArrayList<>();
    for (var teil : teile.stream().filter(teil -> !nurHinweise(teil, katalog)).toList()) {
      var lage = orakel(teil, katalog, belegung);
      if (lage == null) {
        return null;
      }
      lagen.add(lage);
    }
    return lagen;
  }

  private static boolean nurHinweise(Bedingungsausdruck ausdruck, Bedingungskatalog katalog) {
    return switch (ausdruck) {
      case BedingungsId id -> katalog.wirkung(id) == Wirkung.HINWEIS;
      case Und(var teile) -> teile.stream().allMatch(teil -> nurHinweise(teil, katalog));
      case Oder(var teile) -> teile.stream().allMatch(teil -> nurHinweise(teil, katalog));
      case GenauEines(var teile) -> teile.stream().allMatch(teil -> nurHinweise(teil, katalog));
      case Folge(var teile) -> teile.stream().allMatch(teil -> nurHinweise(teil, katalog));
      default -> false;
    };
  }

  private static boolean nurWirkung(
      Bedingungsausdruck ausdruck, Bedingungskatalog katalog, Wirkung wirkung) {
    return switch (ausdruck) {
      case BedingungsId id ->
          katalog.wirkung(id) == wirkung || katalog.wirkung(id) == Wirkung.HINWEIS;
      case Und(var teile) -> teile.stream().allMatch(teil -> nurWirkung(teil, katalog, wirkung));
      case Oder(var teile) -> teile.stream().allMatch(teil -> nurWirkung(teil, katalog, wirkung));
      case GenauEines(var teile) ->
          teile.stream().allMatch(teil -> nurWirkung(teil, katalog, wirkung));
      case Folge(var teile) -> teile.stream().allMatch(teil -> nurWirkung(teil, katalog, wirkung));
      default -> false;
    };
  }

  private static boolean nurBedingungen(
      Bedingungsausdruck ausdruck, Bedingungskatalog katalog, List<BedingungsId> ids) {
    return switch (ausdruck) {
      case BedingungsId id -> {
        if (!katalog.wirkungen().containsKey(id)) {
          yield false;
        }
        if (!ids.contains(id)) {
          ids.add(id);
        }
        yield true;
      }
      case Und(var teile) -> teile.stream().allMatch(teil -> nurBedingungen(teil, katalog, ids));
      case Oder(var teile) -> teile.stream().allMatch(teil -> nurBedingungen(teil, katalog, ids));
      case GenauEines(var teile) ->
          teile.stream().allMatch(teil -> nurBedingungen(teil, katalog, ids));
      case Folge(var teile) -> teile.stream().allMatch(teil -> nurBedingungen(teil, katalog, ids));
      default -> false;
    };
  }

  private static Bedingungskatalog gemischterKatalog() {
    Map<BedingungsId, Wirkung> wirkungen = new HashMap<>();
    for (int i = 1; i <= VARIABLEN; i++) {
      wirkungen.put(new BedingungsId(i), Wirkung.VORAUSSETZUNG);
      wirkungen.put(new BedingungsId(VARIABLEN + i), Wirkung.ANFORDERUNG);
    }
    return new Bedingungskatalog(wirkungen, Map.of(), Map.of());
  }

  @Provide
  Arbitrary<Bedingungsausdruck> gemischt() {
    return Arbitraries.recursive(
        () -> Arbitraries.integers().between(1, VARIABLEN * 2).map(BedingungsId::new),
        kind -> {
          var teile = kind.list().ofMinSize(2).ofMaxSize(3);
          return Arbitraries.oneOf(
              teile.map(Und::new),
              teile.map(Oder::new),
              teile.map(Folge::new),
              teile.map(GenauEines::new));
        },
        0,
        3);
  }

  @Provide
  Arbitrary<List<Boolean>> werte() {
    return Arbitraries.of(true, false).list().ofSize(VARIABLEN * 2);
  }
}
