package de.dmnsoftware.mako.pruefung.internal.domain.antwort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.nachricht.Nachricht;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.pruefung.internal.domain.pruefen.Fehlerort;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Verstossart;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Strukturbefund;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Strukturfehler;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class AntwortRundwegTest {

  private static final MarktpartnerId WIR = new MarktpartnerId("9900000000011", Vergabestelle.BDEW);
  private static final MarktpartnerId PARTNER =
      new MarktpartnerId("9900000000029", Vergabestelle.BDEW);
  private static final Instant JETZT = Instant.parse("2026-10-05T09:15:00Z");
  private static final Segment UNB =
      new Segment(
          "UNB",
          Datenelement.of("UNOC", "3"),
          Datenelement.of(PARTNER.id(), "500"),
          Datenelement.of(WIR.id(), "500"),
          Datenelement.of("261005", "0915"),
          Datenelement.of("MK55078"));
  private static final ErcZuordnung ERC =
      new ErcZuordnung(
          Map.of(
              Verstossart.PFLICHT_FEHLT, new ErcZuordnung.Fehlercode("Z29", true),
              Verstossart.PID_NICHT_VERARBEITET, new ErcZuordnung.Fehlercode("Z31", false),
              Verstossart.ZEITINTERVALL_NEGATIV, new ErcZuordnung.Fehlercode("Z34", false)));

  @Test
  void contrlAufInterchangeEbene() {
    var contrl = new Contrlbau(Nachrichtenkennung.CONTRL).interchangefehler("1", UNB, 26);

    assertThat(contrl.antwort().datenaustauschreferenz()).isEqualTo("MK55078");
    assertThat(contrl.antwort().absender())
        .isEqualTo(new Contrl.Partnerangabe(PARTNER.id(), "500"));
    assertThat(contrl.antwort().fehlercode()).hasValue(26);
    assertThat(rundweg(contrl)).isEqualTo(contrl);
  }

  @Test
  void contrlMitSegmentUndDatenelementfehlern() {
    var fehler =
        new Contrlbau.Nachrichtenfehler(
            "1",
            Nachrichtenkennung.UTILMD.alsDatenelement(),
            OptionalInt.empty(),
            List.of(
                    new Strukturbefund(Strukturfehler.SEGMENT_NICHT_ERLAUBT, 7, "BGM", 0, 0),
                    new Strukturbefund(Strukturfehler.WERT_NICHT_ERLAUBT, 10, "RFF", 2, 2),
                    new Strukturbefund(Strukturfehler.ZU_LANG, 10, "RFF", 2, 2))
                .stream()
                .map(Contrlbau.Segmentbefund::von)
                .toList());
    var contrl =
        new Contrlbau(Nachrichtenkennung.CONTRL).nachrichtenfehler("1", UNB, List.of(fehler));

    var segmente = contrl.nachrichten().getFirst().segmentfehler();
    assertThat(segmente).extracting(Contrl.Segmentfehler::segmentposition).containsExactly(7, 10);
    assertThat(segmente.getFirst().fehlercode()).hasValue(15);
    assertThat(segmente.get(1).elementfehler())
        .extracting(Contrl.Datenelementfehler::fehlercode)
        .containsExactly(12, 39);
    assertThat(rundweg(contrl)).isEqualTo(contrl);
  }

  @Test
  void fremdeWerteWerdenAufIhreMigLaengeGekuerzt() {
    var fehler =
        new Contrlbau.Nachrichtenfehler(
            "R".repeat(8_166),
            Datenelement.of("UTILMDXX", "DDDD", "11AA", "UNUN", "S2.2XYZ", "ZU", "VIEL"),
            OptionalInt.of(12),
            List.of());
    var leer =
        new Contrlbau.Nachrichtenfehler(
            "", Nachrichtenkennung.UTILMD.alsDatenelement(), OptionalInt.of(12), List.of());
    var contrl =
        new Contrlbau(Nachrichtenkennung.CONTRL).nachrichtenfehler("1", UNB, List.of(fehler, leer));

    var antworten = contrl.nachrichten();
    assertThat(antworten.getFirst().nachrichtenreferenz()).isEqualTo("R".repeat(14));
    assertThat(antworten.getFirst().kennung())
        .isEqualTo(Datenelement.of("UTILMD", "DDD", "11A", "UNU", "S2.2XY"));
    assertThat(antworten.get(1).nachrichtenreferenz()).isEqualTo("0");
    assertThat(rundweg(contrl)).isEqualTo(contrl);
  }

  @Test
  void ueberlangeAngabenImRohenUnbWerdenGekuerzt() {
    var unb =
        new Segment(
            "UNB",
            Datenelement.of("UNOC", "3"),
            Datenelement.of("9".repeat(40), "50000"),
            Datenelement.of("9900000000011", "500"),
            Datenelement.of("261005", "0915"),
            Datenelement.of("X".repeat(20)));

    var antwort = new Contrlbau(Nachrichtenkennung.CONTRL).interchangefehler("1", unb, 7).antwort();

    assertThat(antwort.datenaustauschreferenz()).isEqualTo("X".repeat(14));
    assertThat(antwort.absender()).isEqualTo(new Contrl.Partnerangabe("9".repeat(35), "5000"));
  }

  @Test
  void eineFehlermeldungMitAllenFehlernUndAnerkennungenEinzeln() {
    var bau = new Aperakbau(Nachrichtenkennung.APERAK);
    var bezug =
        new Aperakbau.Bezug(
            WIR, PARTNER, "MK55078", Instant.parse("2026-10-05T09:15:00Z"), JETZT, "P313");
    var fehlermeldung =
        bau.fehlermeldung(
                bezug,
                List.of(
                    new Aperakbau.Fehler(
                        "1",
                        "D55078",
                        Optional.of("V1"),
                        ERC.fuer(Verstossart.PFLICHT_FEHLT),
                        new Fehlerort("Beginn zum", Optional.of("DTM+92:2026?+00'")),
                        List.of()),
                    new Aperakbau.Fehler(
                        "1",
                        "D55078",
                        Optional.of("V2"),
                        ERC.fuer(Verstossart.PID_NICHT_VERARBEITET),
                        new Fehlerort("Prüfidentifikator"),
                        List.of()),
                    new Aperakbau.Fehler(
                        "1",
                        "D55078",
                        Optional.of("V3"),
                        ERC.fuer(Verstossart.ZEITINTERVALL_NEGATIV),
                        new Fehlerort("x"),
                        List.of("DTM+163:202609302200?+00:303'", "DTM+164:202609302200?+00:303'"))))
            .orElseThrow();
    var anerkennungen =
        bau.anerkennungen(
            bezug,
            List.of(
                new Aperakbau.Anerkennung("1", "D1", Optional.of("V3")),
                new Aperakbau.Anerkennung("2", "D2", Optional.empty())));

    assertThat(fehlermeldung.dokumentenname()).isEqualTo("313");
    assertThat(fehlermeldung.anwendungsfehler())
        .extracting(
            fehler -> fehler.fehlercode(),
            fehler -> fehler.fehlerort().size(),
            fehler -> fehler.information().size())
        .containsExactly(tuple("Z29", 2, 0), tuple("Z31", 0, 0), tuple("Z34", 0, 2));
    assertThat(anerkennungen)
        .extracting(aperak -> aperak.kopf().referenz())
        .containsExactly("1", "2");
    assertThat(anerkennungen).extracting(aperak -> aperak.dokumentenname()).containsOnly("312");
    assertThat(bau.fehlermeldung(bezug, List.of())).isEmpty();
    assertThat(rundweg(fehlermeldung)).isEqualTo(fehlermeldung);
    assertThat(rundweg(anerkennungen.toArray(Nachricht[]::new))).isEqualTo(anerkennungen);
  }

  @Test
  void fehlerortWirdAmWortendeGekuerzt() {
    var lang = "Wort ".repeat(120);
    var teile = new Fehlerort(lang, Optional.of("x".repeat(600))).teile();

    assertThat(teile.getFirst()).hasSizeLessThanOrEqualTo(512).doesNotEndWith(" ").endsWith("Wort");
    assertThat(teile.get(1)).hasSize(512);
  }

  private static Nachricht rundweg(Nachricht nachricht) {
    return rundweg(new Nachricht[] {nachricht}).getFirst();
  }

  private static List<Nachricht> rundweg(Nachricht... nachrichten) {
    var bytes = new Testinterchange(new Testkennungen(1), JETZT).bytes(WIR, PARTNER, nachrichten);
    var leser = new InterchangeLeser(new ByteArrayInputStream(bytes));
    var lesend = new Nachrichtenleser(leser.trennzeichen());
    List<Nachricht> gelesen = new ArrayList<>();
    new Nachrichtensammler(leser).forEachRemaining(rohling -> gelesen.add(lesend.lesen(rohling)));
    return gelesen;
  }
}
