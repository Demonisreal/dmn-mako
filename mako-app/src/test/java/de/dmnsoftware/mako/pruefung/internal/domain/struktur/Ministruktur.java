package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class Ministruktur {

  public static final String ABSENDER =
      MarktpartnerId.mitPruefziffer("990000000002", Vergabestelle.BDEW).id();
  public static final String EMPFAENGER =
      MarktpartnerId.mitPruefziffer("990000000001", Vergabestelle.BDEW).id();

  public static final Migstruktur UTILMD =
      new Migstruktur(
          "UTILMD",
          Optional.of("00005"),
          List.of(
              segment(
                  "00001",
                  "UNH",
                  Migstatus.M,
                  1,
                  element("0062", 0, 0, Migstatus.M, "an..14"),
                  element("0065", 1, 0, Migstatus.M, "an..6", "UTILMD"),
                  element("0057", 1, 4, Migstatus.M, "an..6", "S2.2")),
              segment(
                  "00002",
                  "BGM",
                  Migstatus.M,
                  1,
                  element("1001", 0, 0, Migstatus.M, "an..3", "E01", "E03"),
                  element("1004", 1, 0, Migstatus.M, "an..35")),
              segment(
                  "00003", "DTM+137", Migstatus.M, 1, element("2380", 0, 1, Migstatus.M, "an..35")),
              gruppe(
                  "SG2",
                  Migstatus.M,
                  99,
                  segment(
                      "00004",
                      "NAD+MS/MR",
                      Migstatus.M,
                      1,
                      element("3039", 1, 0, Migstatus.M, "an..35"))),
              gruppe(
                  "SG4",
                  Migstatus.M,
                  99999,
                  segment(
                      "00005",
                      "IDE+24",
                      Migstatus.M,
                      1,
                      element("7402", 1, 0, Migstatus.M, "an..35")),
                  segment(
                      "00006",
                      "DTM+92",
                      Migstatus.C,
                      1,
                      element("2380", 0, 1, Migstatus.M, "an..35")),
                  segment(
                      "00007",
                      "DTM+93",
                      Migstatus.C,
                      1,
                      element("2380", 0, 1, Migstatus.M, "an..35")),
                  segment(
                      "00008",
                      "STS+7",
                      Migstatus.C,
                      1,
                      element("9013", 2, 0, Migstatus.C, "an..3"),
                      element("9013", 3, 0, Migstatus.C, "an..3")),
                  gruppe(
                      "SG5",
                      Migstatus.C,
                      99,
                      segment(
                          "00009",
                          "LOC+Z16",
                          Migstatus.M,
                          1,
                          element("3225", 1, 0, Migstatus.M, "an..35"))),
                  gruppe(
                      "SG6",
                      Migstatus.M,
                      9,
                      segment(
                          "00010",
                          "RFF+Z13",
                          Migstatus.M,
                          1,
                          element("1154", 0, 1, Migstatus.M, "n5"))),
                  gruppe(
                      "SG8",
                      Migstatus.C,
                      99,
                      segment(
                          "00011",
                          "SEQ+Z79",
                          Migstatus.M,
                          1,
                          element("1050", 1, 0, Migstatus.C, "an..35")),
                      segment("00012", "PIA+5", Migstatus.M, 1),
                      gruppe(
                          "SG10",
                          Migstatus.C,
                          99,
                          segment("00013", "CCI+Z66", Migstatus.M, 1),
                          segment("00014", "CAV", Migstatus.C, 9))),
                  gruppe(
                      "SG8",
                      Migstatus.C,
                      99,
                      segment(
                          "00015",
                          "SEQ+ZH0",
                          Migstatus.M,
                          1,
                          element("1050", 1, 0, Migstatus.C, "an..35"))))));

  private Ministruktur() {}

  public static Nachrichtenrohling rohling(String... segmente) {
    var text = new StringBuilder();
    text.append("UNB+UNOC:3+")
        .append(ABSENDER)
        .append(":500+")
        .append(EMPFAENGER)
        .append(":500+261001:1200+REF1'");
    for (var segment : segmente) {
      text.append(segment).append('\'');
    }
    text.append("UNT+").append(segmente.length + 1).append("+1'UNZ+1+REF1'");
    var leser =
        new InterchangeLeser(
            new ByteArrayInputStream(text.toString().getBytes(StandardCharsets.ISO_8859_1)));
    return new Nachrichtensammler(leser).next();
  }

  public static Segmentbaum baum(String... segmente) {
    return new Strukturleser(UTILMD).lies(rohling(segmente));
  }

  static Segmentdefinition segment(
      String nr, String kennung, Migstatus status, int maxWdh, Elementdefinition... elemente) {
    return new Segmentdefinition(nr, Segmentmuster.aus(kennung), status, maxWdh, List.of(elemente));
  }

  static Gruppendefinition gruppe(
      String name, Migstatus status, int maxWdh, Strukturelement... inhalt) {
    return new Gruppendefinition(name, status, maxWdh, List.of(inhalt));
  }

  static Elementdefinition element(
      String de, int element, int komponente, Migstatus status, String format, String... werte) {
    return new Elementdefinition(
        de, element, komponente, status, Optional.of(Elementformat.aus(format)), Set.of(werte));
  }
}
