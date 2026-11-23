package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

final class Ausdruecke {

  static final String UB1 = "([931] ∧ [932] [490]) ⊻ ([931] ∧ [933] [491])";

  static final Zeittabelle ZEITTABELLE =
      new Zeittabelle(
          List.of(
              abschnitt("2025-10-26T01:00:00Z", "2026-03-29T01:00:00Z", false),
              abschnitt("2026-03-29T01:00:00Z", "2026-10-25T01:00:00Z", true),
              abschnitt("2026-10-25T01:00:00Z", "2027-03-28T01:00:00Z", false),
              abschnitt("2027-03-28T01:00:00Z", "2027-10-31T01:00:00Z", true),
              abschnitt("2027-10-31T01:00:00Z", "2028-03-26T01:00:00Z", false)));

  private Ausdruecke() {}

  private static Zeittabelle.Abschnitt abschnitt(String beginn, String ende, boolean sommerzeit) {
    return new Zeittabelle.Abschnitt(Instant.parse(beginn), Instant.parse(ende), sommerzeit);
  }

  static Bedingungskatalog katalog() {
    Map<BedingungsId, Wirkung> wirkungen = new HashMap<>();
    IntStream.of(32, 33, 35, 36, 38, 80, 92, 93, 119, 131, 144, 476, 478, 490, 491)
        .forEach(nummer -> wirkungen.put(b(nummer), Wirkung.VORAUSSETZUNG));
    IntStream.of(510, 514, 522, 523, 525, 535, 553, 575)
        .forEach(nummer -> wirkungen.put(b(nummer), Wirkung.HINWEIS));
    IntStream.of(41, 495, 914, 931, 932, 933, 937, 950, 951, 960, 2061)
        .forEach(nummer -> wirkungen.put(b(nummer), Wirkung.ANFORDERUNG));
    wirkungen.put(b(130), Wirkung.BEDINGTE_ANFORDERUNG);
    wirkungen.put(b(133), Wirkung.BEDINGTE_ANFORDERUNG);
    return new Bedingungskatalog(
        wirkungen,
        Map.of(1, AusdruckParser.lies(UB1)),
        Map.of(1, Bedingungsausdruck.IMMER, 4, b(92), 5, b(93)));
  }

  static BedingungsId b(int nummer) {
    return new BedingungsId(nummer);
  }

  static Und und(Bedingungsausdruck... teile) {
    return new Und(List.of(teile));
  }

  static Oder oder(Bedingungsausdruck... teile) {
    return new Oder(List.of(teile));
  }

  static GenauEines genauEines(Bedingungsausdruck... teile) {
    return new GenauEines(List.of(teile));
  }

  static Folge folge(Bedingungsausdruck... teile) {
    return new Folge(List.of(teile));
  }

  static final String ZEITPUNKT_MSCONS = "[UB1] ∧ [495] ∧ ([130] ∨ [133])";

  static Anforderung.Bedingung a(int nummer) {
    return new Anforderung.Bedingung(b(nummer));
  }
}
