package de.dmnsoftware.mako.pruefung.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Ebene;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.kalender.Werktagskalender;
import de.dmnsoftware.mako.edifact.api.Abbruchgrund;
import de.dmnsoftware.mako.edifact.api.AntwortdateiZumVersand;
import de.dmnsoftware.mako.edifact.api.ContrlZumVersand;
import de.dmnsoftware.mako.edifact.api.GeleseneNachricht;
import de.dmnsoftware.mako.edifact.api.InterchangeAbgebrochen;
import de.dmnsoftware.mako.edifact.api.InterchangeGelesen;
import de.dmnsoftware.mako.edifact.api.InterchangeUnlesbar;
import de.dmnsoftware.mako.edifact.api.Syntaxbefund;
import de.dmnsoftware.mako.edifact.api.Unb;
import de.dmnsoftware.mako.pruefung.api.Klaerungsgrund;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import de.dmnsoftware.mako.pruefung.api.PruefungFehlgeschlagen;
import de.dmnsoftware.mako.pruefung.api.Zuordnungsauskunft;
import de.dmnsoftware.mako.pruefung.api.Zuordnungsbefund;
import de.dmnsoftware.mako.pruefung.internal.adapter.regeln.YamlRegelwerkLader;
import de.dmnsoftware.mako.pruefung.internal.domain.Antwortzeile;
import de.dmnsoftware.mako.pruefung.internal.domain.Pruefergebnis;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Eingangsbewertung;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Frist;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversionswahl;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

class InterchangePruefenTest {

  private static final Formatversionswahl WAHL =
      new Formatversionswahl(
          new YamlRegelwerkLader(new PathMatchingResourcePatternResolver())
              .lade(List.of("classpath*:regeln/")));
  private static final Instant JETZT = Instant.parse("2026-10-05T09:20:00Z");
  private static final Instant EMPFANGEN = Instant.parse("2026-10-05T09:16:00Z");
  private static final Werktagskalender KALENDER = Werktagsdateien.laden();

  private final Map<UUID, Nachrichtenrohling> rohlinge = new HashMap<>();
  private final List<Object> ereignisse = new ArrayList<>();
  private final FakeErgebnisse ergebnisse = new FakeErgebnisse();
  private Optional<Zuordnungsauskunft> zuordnung = Optional.empty();
  private Clock uhr = Clock.fixed(JETZT, ZoneOffset.UTC);
  private Consumer<UUID> beimLaden = _ -> {};

  @Test
  void gueltigeUtilmdErgibtEineAnerkennung() {
    pruefe(gelesen(55078));

    var antwort = einziges(AntwortdateiZumVersand.class);
    assertThat(antwort.aperaks())
        .singleElement()
        .satisfies(aperak -> {
          assertThat(aperak.dokumentenname()).isEqualTo("312");
          assertThat(aperak.bezugVorgang()).contains("V55078");
        });
    assertThat(einziges(NachrichtGeprueft.class).verarbeitbar())
        .singleElement()
        .satisfies(vorfall -> assertThat(vorfall.pruefidentifikator()).isEqualTo("55078"));
    assertThat(ergebnisse.ergebnisse)
        .extracting(Pruefergebnis::ergebnis)
        .containsExactly(Pruefergebnis.Ergebnis.VERARBEITBAR, Pruefergebnis.Ergebnis.VERARBEITBAR);
    assertThat(ergebnisse.antworten)
        .singleElement()
        .satisfies(zeile -> {
          assertThat(zeile.art()).isEqualTo(Antwortzeile.Art.APERAK_312);
          assertThat(zeile.frist()).isEqualTo(new Frist(EMPFANGEN.plusSeconds(45 * 60), false));
          assertThat(zeile.auftrag()).contains(antwort.auftrag());
        });
  }

  @Test
  void ahbFehlerErgibtEineFehlermeldung() {
    pruefe(
        gelesen(
            text(55078)
                .replace("DTM+92:202610312300?+00:303'\n", "")
                .replace("UNT+23+1'", "UNT+22+1'")));

    var antwort = einziges(AntwortdateiZumVersand.class);
    assertThat(antwort.aperaks())
        .singleElement()
        .satisfies(aperak -> {
          assertThat(aperak.dokumentenname()).isEqualTo("313");
          assertThat(aperak.anwendungsfehler())
              .singleElement()
              .satisfies(fehler -> {
                assertThat(fehler.fehlercode()).isEqualTo("Z29");
                assertThat(fehler.vorgangsnummer()).contains("V55078");
                assertThat(fehler.fehlerort()).containsExactly("Beginn zum");
                assertThat(fehler.information()).isEmpty();
              });
        });
    assertThat(einziges(PruefungFehlgeschlagen.GeschaeftsvorfallAbgelehnt.class).fehlercodes())
        .containsExactly("Z29");
    assertThat(einziges(NachrichtGeprueft.class).verarbeitbar()).isEmpty();
    assertThat(ergebnisse.ergebnisse.getFirst().ergebnis())
        .isEqualTo(Pruefergebnis.Ergebnis.AHB_FEHLER);
  }

  @Test
  void kopffehlerErgibtNachrichtAbgelehnt() {
    pruefe(gelesen(text(55078).replace("DTM+137:202610050915?+00", "DTM+137:202610050915?+01")));

    assertThat(einziges(AntwortdateiZumVersand.class).aperaks().getFirst().anwendungsfehler())
        .allSatisfy(fehler -> assertThat(fehler.vorgangsnummer()).isEmpty());
    assertThat(einziges(PruefungFehlgeschlagen.NachrichtAbgelehnt.class).fehlercodes())
        .contains("Z35");
  }

  @Test
  void fremdeRolleErgibtZ31() {
    pruefe(gelesen(text(55002).replace("RFF+Z13:55002", "RFF+Z13:55001")));

    assertThat(einziges(AntwortdateiZumVersand.class).aperaks().getFirst().anwendungsfehler())
        .singleElement()
        .satisfies(fehler -> {
          assertThat(fehler.fehlercode()).isEqualTo("Z31");
          assertThat(fehler.fehlerort()).isEmpty();
        });
  }

  @Test
  void zuordnungsfehlerAusDerAuskunftErgibtDessenCode() {
    zuordnung =
        Optional.of((mandant, pid, absender, bezug, malo, stichtag) ->
            new Zuordnungsbefund.NichtZugeordnet("Z33"));

    pruefe(gelesen(55078));

    assertThat(einziges(AntwortdateiZumVersand.class).aperaks().getFirst().anwendungsfehler())
        .extracting(fehler -> fehler.fehlercode())
        .containsExactly("Z33");
  }

  @Test
  void pidOhneSchabloneIstKlaerfallOhneAntwort() {
    var ohneSchablone =
        WAHL.gueltig(JETZT).orElseThrow().pruefidentifikatoren().angaben().stream()
            .filter(angabe ->
                angabe.typ().equals("UTILMD")
                    && angabe.empfaengerLieferant()
                    && !angabe.schablone())
            .findFirst()
            .orElseThrow();

    pruefe(
        gelesen(text(55002).replace("RFF+Z13:55002", "RFF+Z13:" + ohneSchablone.pid().alsText())));

    assertThat(alle(AntwortdateiZumVersand.class)).isEmpty();
    assertThat(einziges(PruefungFehlgeschlagen.GeschaeftsvorfallZurKlaerung.class).grund())
        .isEqualTo(Klaerungsgrund.PID_OHNE_SCHABLONE);
  }

  @Test
  void syntaxfehlerErgibtEineContrl() {
    pruefe(gelesen(text(55002).replace("RFF+Z13:55002", "RFF+Z13:99999")));

    var contrl = einziges(ContrlZumVersand.class).contrl();
    assertThat(contrl.nachrichten())
        .singleElement()
        .satisfies(antwort ->
            assertThat(antwort.segmentfehler().getFirst().elementfehler().getFirst().fehlercode())
                .isEqualTo(12));
    assertThat(alle(AntwortdateiZumVersand.class)).isEmpty();
    assertThat(einziges(PruefungFehlgeschlagen.UebertragungsdateiAbgelehnt.class).auftrag())
        .isEqualTo(einziges(ContrlZumVersand.class).auftrag());
    assertThat(ergebnisse.antworten.getFirst().frist().faelligBis())
        .isEqualTo(EMPFANGEN.plusSeconds(15 * 60));
  }

  @Test
  void unbekannteFormatversionErgibtUcm12() {
    pruefe(gelesen(text(55002).replace("UTILMD:D:11A:UN:S2.2", "UTILMD:D:11A:UN:S9.8")));

    assertThat(einziges(ContrlZumVersand.class).contrl().nachrichten().getFirst().fehlercode())
        .hasValue(12);
  }

  @Test
  void dubletteErgibtUci26() {
    var eingang = gelesen(55078);
    pruefe(
        new InterchangeGelesen(
            eingang.interchange(),
            eingang.eingang(),
            eingang.mandant(),
            eingang.empfangenUm(),
            eingang.unb(),
            true,
            eingang.nachrichten()));

    assertThat(einziges(ContrlZumVersand.class).contrl().antwort().fehlercode()).hasValue(26);
  }

  @Test
  void zweiUtilmdInEinerDateiSindKlaerfall() {
    var erste = gelesen(55078);
    var zweite = gelesen(55080);
    pruefe(
        new InterchangeGelesen(
            erste.interchange(),
            erste.eingang(),
            "demo",
            EMPFANGEN,
            erste.unb(),
            false,
            List.of(erste.nachrichten().getFirst(), zweite.nachrichten().getFirst())));

    assertThat(einziges(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class).grund())
        .isEqualTo(Klaerungsgrund.HUELLREGEL_VERLETZT);
    assertThat(alle(AntwortdateiZumVersand.class)).isEmpty();
    assertThat(alle(ContrlZumVersand.class)).isEmpty();
  }

  @Test
  void unbrauchbarerUnbIstKlaerfallOhneContrl() {
    pruefe(
        new InterchangeUnlesbar(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "demo",
            EMPFANGEN,
            new Unb.Unbrauchbar("0020 fehlt"),
            List.of(),
            Optional.empty()));

    assertThat(einziges(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class).grund())
        .isEqualTo(Klaerungsgrund.UNB_UNBRAUCHBAR);
    assertThat(alle(ContrlZumVersand.class)).isEmpty();
    assertThat(ergebnisse.ergebnisse)
        .singleElement()
        .extracting(Pruefergebnis::nachrichtentyp)
        .isEqualTo("UNBEKANNT");
  }

  @Test
  void falscherEmpfaengerErgibtUci7() {
    var unb = gelesen(55078).unb().segment();
    pruefe(
        new InterchangeUnlesbar(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "demo",
            EMPFANGEN,
            new Unb.Roh(unb),
            List.of(
                new Syntaxbefund(
                    Grund.EMPFAENGER_FALSCH, Ebene.UCI, 1, "UNB", 4, 1, Optional.empty())),
            Optional.empty()));

    var contrl = einziges(ContrlZumVersand.class);
    assertThat(contrl.contrl().antwort().fehlercode()).hasValue(7);
    assertThat(contrl.umschlag().absender().id()).isEqualTo("9900000000011");
    assertThat(contrl.umschlag().empfaenger())
        .isEqualTo(new Contrl.Partnerangabe("9900000000029", "500"));
  }

  @Test
  void parserfehlerInDerNachrichtErgibtContrlAufIhrerEbene() {
    var unb = gelesen(55078).unb().segment();
    var bezug =
        new Syntaxbefund.Nachrichtenbezug(
            "1", Datenelement.of("UTILMD", "D", "11A", "UN", "S2.2"), 5);
    pruefe(
        new InterchangeUnlesbar(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "demo",
            EMPFANGEN,
            new Unb.Gelesen(gelesen(55078).unb().kopf(), unb),
            List.of(
                new Syntaxbefund(
                    Grund.WERT_UNGUELTIG, Ebene.UCD, 6, "DTM", 2, 2, Optional.of(bezug))),
            Optional.empty()));

    var antwort = einziges(ContrlZumVersand.class).contrl().nachrichten().getFirst();
    assertThat(antwort.segmentfehler().getFirst().segmentposition()).isEqualTo(5);
    assertThat(
            antwort
                .segmentfehler()
                .getFirst()
                .elementfehler()
                .getFirst()
                .stelle()
                .elementposition())
        .isEqualTo(2);
  }

  @Test
  void eingehendeContrlMitFehlerBekommtKeineAntwort() {
    var unb = gelesen(55078).unb().segment();
    var bezug =
        new Syntaxbefund.Nachrichtenbezug(
            "1", Datenelement.of("CONTRL", "D", "3", "UN", "2.0b"), 2);
    pruefe(
        new InterchangeUnlesbar(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "demo",
            EMPFANGEN,
            new Unb.Roh(unb),
            List.of(
                new Syntaxbefund(
                    Grund.UNERWARTETES_SEGMENT, Ebene.UCS, 3, "UCI", 0, 0, Optional.of(bezug))),
            Optional.empty()));

    assertThat(alle(ContrlZumVersand.class)).isEmpty();
    assertThat(einziges(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class).grund())
        .isEqualTo(Klaerungsgrund.CONTRL_MIT_FEHLER);
  }

  @Test
  void eingehendeAperakBekommtKeineAntwort() {
    var wir = new MarktpartnerId("9900000000011", Vergabestelle.BDEW);
    var partner = new MarktpartnerId("9900000000029", Vergabestelle.BDEW);
    var nachrichten = new Testnachrichten(EMPFANGEN.truncatedTo(ChronoUnit.MINUTES));
    var anmeldung =
        nachrichten.anmeldung(wir, partner, MaloId.mitPruefziffer("5123869678"), EMPFANGEN);
    var aperak =
        nachrichten.fehlermeldung(
            anmeldung, "REF1", EMPFANGEN.truncatedTo(ChronoUnit.MINUTES), partner, wir, "Z29");
    var bytes =
        new Testinterchange(new Testkennungen(7), EMPFANGEN.truncatedTo(ChronoUnit.MINUTES))
            .bytes(partner, wir, aperak);

    pruefe(gelesen(new String(bytes, StandardCharsets.ISO_8859_1)));

    assertThat(alle(AntwortdateiZumVersand.class)).isEmpty();
    assertThat(alle(ContrlZumVersand.class)).isEmpty();
    assertThat(einziges(NachrichtGeprueft.class).typ()).isEqualTo("APERAK");
  }

  @Test
  void dasselbeEreignisZweimalErgibtEinErgebnis() {
    var eingang = gelesen(55078);

    pruefe(eingang);
    pruefe(eingang);

    assertThat(alle(AntwortdateiZumVersand.class)).hasSize(1);
    assertThat(ergebnisse.ergebnisse).hasSize(2);
  }

  @Test
  void lueckeImLastgangTraegtIhrenOrtImFreitext() {
    pruefe(
        gelesen(
            text(13018)
                .replace(
                    "DTM+164:202609302215?+00:303'\nLIN+1'",
                    "DTM+164:202609302230?+00:303'\nLIN+1'")));

    assertThat(einziges(AntwortdateiZumVersand.class).aperaks().getFirst().anwendungsfehler())
        .singleElement()
        .satisfies(fehler -> {
          assertThat(fehler.fehlercode()).isEqualTo("Z30");
          assertThat(fehler.information())
              .containsExactly("LIN+1'", "Lücke 2026-09-30T22:15:00Z bis 2026-09-30T22:30:00Z");
          assertThat(fehler.fehlerort()).isEmpty();
        });
  }

  @Test
  void negativesIntervallTraegtSeinePaarungImFreitext() {
    pruefe(
        gelesen(
            text(13018)
                .replace(
                    "QTY+220:1.5'\nDTM+163:202609302200?+00:303'\nDTM+164:202609302215?+00:303'",
                    "QTY+220:1.5'\nDTM+163:202609302200?+00:303'\nDTM+164:202609302200?+00:303'")));

    assertThat(einziges(AntwortdateiZumVersand.class).aperaks().getFirst().anwendungsfehler())
        .filteredOn(fehler -> fehler.fehlercode().equals("Z34"))
        .singleElement()
        .satisfies(fehler ->
            assertThat(fehler.information())
                .containsExactly("DTM+163:202609302200?+00:303'", "DTM+164:202609302200?+00:303'"));
  }

  @Test
  void msconsWirdAlsGanzeNachrichtBestaetigt() {
    pruefe(gelesen(13017));

    assertThat(einziges(AntwortdateiZumVersand.class).aperaks())
        .singleElement()
        .satisfies(aperak -> assertThat(aperak.bezugVorgang()).isEmpty());
    assertThat(ergebnisse.antworten.getFirst().frist().faelligBis())
        .isEqualTo(Instant.parse("2026-10-06T10:00:00Z"));
  }

  @Test
  void eingehendeContrlAlsDubletteBekommtKeineAntwort() {
    var eingang = contrl(Contrl.Aktion.BESTAETIGT, "CONTRL:D:3:UN:2.0b");
    pruefe(
        new InterchangeGelesen(
            eingang.interchange(),
            eingang.eingang(),
            eingang.mandant(),
            eingang.empfangenUm(),
            eingang.unb(),
            true,
            eingang.nachrichten()));

    assertThat(alle(ContrlZumVersand.class)).isEmpty();
    assertThat(einziges(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class).grund())
        .isEqualTo(Klaerungsgrund.CONTRL_MIT_FEHLER);
  }

  @Test
  void eingehendeContrlMitZurueckweisungBekommtKeineAntwort() {
    pruefe(contrl(Contrl.Aktion.ZURUECKGEWIESEN, "CONTRL:D:3:UN:2.0b"));

    assertThat(alle(ContrlZumVersand.class)).isEmpty();
    assertThat(einziges(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class).grund())
        .isEqualTo(Klaerungsgrund.CONTRL_MIT_FEHLER);
    assertThat(alle(NachrichtGeprueft.class)).hasSize(1);
  }

  @Test
  void bestaetigteContrlMitNachrichtenfehlernIstKlaerfall() {
    var fehler =
        new Contrl.Nachrichtenantwort(
            "1",
            Nachrichtenkennung.UTILMD.alsDatenelement(),
            Contrl.Aktion.ZURUECKGEWIESEN,
            OptionalInt.of(12),
            Optional.empty(),
            Optional.empty(),
            List.of());

    pruefe(
        contrl(
            Contrl.Aktion.BESTAETIGT,
            "CONTRL:D:3:UN:2.0b",
            List.of(fehler),
            UnaryOperator.identity()));

    assertThat(alle(ContrlZumVersand.class)).isEmpty();
    assertThat(einziges(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class).grund())
        .isEqualTo(Klaerungsgrund.CONTRL_MIT_FEHLER);
  }

  @Test
  void nichtLesbareContrlIstKlaerfall() {
    pruefe(
        contrl(
            Contrl.Aktion.BESTAETIGT,
            "CONTRL:D:3:UN:2.0b",
            List.of(),
            text -> text.replaceFirst("(UCI\\+[^']*)\\+7'", "$1+9'")));

    assertThat(alle(ContrlZumVersand.class)).isEmpty();
    assertThat(einziges(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class).grund())
        .isEqualTo(Klaerungsgrund.CONTRL_MIT_FEHLER);
  }

  @Test
  void eingehendeBestaetigungIstVerarbeitbar() {
    pruefe(contrl(Contrl.Aktion.BESTAETIGT, "CONTRL:D:3:UN:2.0b"));

    assertThat(alle(ContrlZumVersand.class)).isEmpty();
    assertThat(alle(PruefungFehlgeschlagen.class)).isEmpty();
    assertThat(ergebnisse.ergebnisse)
        .extracting(Pruefergebnis::ergebnis)
        .containsOnly(Pruefergebnis.Ergebnis.VERARBEITBAR);
  }

  @Test
  void eingehendeContrlMitUnbekannterKennungIstKlaerfall() {
    pruefe(contrl(Contrl.Aktion.BESTAETIGT, "CONTRL:D:3:UN:2.0a"));

    assertThat(alle(ContrlZumVersand.class)).isEmpty();
    assertThat(alle(NachrichtGeprueft.class)).isEmpty();
    assertThat(ergebnisse.ergebnisse)
        .allSatisfy(ergebnis -> {
          assertThat(ergebnis.ergebnis()).isEqualTo(Pruefergebnis.Ergebnis.KLAERUNG);
          assertThat(ergebnis.regelstand()).isEmpty();
        });
  }

  @Test
  void dubletteHatDieFristIhresTyps() {
    var eingang = gelesen(55078);
    pruefe(
        new InterchangeGelesen(
            eingang.interchange(),
            eingang.eingang(),
            eingang.mandant(),
            eingang.empfangenUm(),
            eingang.unb(),
            true,
            eingang.nachrichten()));

    assertThat(ergebnisse.ergebnisse.getFirst().nachrichtentyp()).isEqualTo("UTILMD");
    assertThat(ergebnisse.antworten.getFirst().frist().faelligBis())
        .isEqualTo(EMPFANGEN.plusSeconds(15 * 60));
  }

  @Test
  void ohneTypGiltDieStrengereContrlFrist() {
    pruefe(
        new InterchangeUnlesbar(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "demo",
            EMPFANGEN,
            new Unb.Roh(gelesen(13017).unb().segment()),
            List.of(
                new Syntaxbefund(
                    Grund.EMPFAENGER_FALSCH, Ebene.UCI, 1, "UNB", 4, 1, Optional.empty())),
            Optional.empty()));

    assertThat(ergebnisse.antworten.getFirst().frist().faelligBis())
        .isEqualTo(EMPFANGEN.plusSeconds(15 * 60));
  }

  @Test
  void klaerfallBekommtEineFristUndEineZeile() {
    var ohneSchablone = ohneSchablone();

    pruefe(gelesen(text(55002).replace("RFF+Z13:55002", "RFF+Z13:" + ohneSchablone)));

    var faellig = EMPFANGEN.plusSeconds(45 * 60);
    assertThat(einziges(PruefungFehlgeschlagen.GeschaeftsvorfallZurKlaerung.class).faelligBis())
        .isEqualTo(faellig);
    assertThat(ergebnisse.antworten)
        .singleElement()
        .satisfies(zeile -> {
          assertThat(zeile.art()).isEqualTo(Antwortzeile.Art.KLAERUNG);
          assertThat(zeile.auftrag()).isEmpty();
          assertThat(zeile.klaerung()).contains(Klaerungsgrund.PID_OHNE_SCHABLONE);
          assertThat(zeile.vorgangsnummer()).contains("V55002");
          assertThat(zeile.frist().faelligBis()).isEqualTo(faellig);
        });
  }

  @Test
  void klaerungDerDateiBekommtDieContrlFrist() {
    var erste = gelesen(55078);
    var zweite = gelesen(55080);
    pruefe(
        new InterchangeGelesen(
            erste.interchange(),
            erste.eingang(),
            "demo",
            EMPFANGEN,
            erste.unb(),
            false,
            List.of(erste.nachrichten().getFirst(), zweite.nachrichten().getFirst())));

    assertThat(einziges(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class).faelligBis())
        .isEqualTo(EMPFANGEN.plusSeconds(15 * 60));
    assertThat(ergebnisse.antworten)
        .singleElement()
        .satisfies(zeile -> {
          assertThat(zeile.klaerung()).contains(Klaerungsgrund.HUELLREGEL_VERLETZT);
          assertThat(zeile.pruefergebnis()).isEqualTo(ergebnisse.ergebnisse.getFirst().id());
        });
  }

  @Test
  void eingangImToleranzfensterWirdGekennzeichnet() {
    var eingang = gelesen(55078);
    var umstellung = Instant.parse("2026-09-30T17:00:00Z");
    pruefe(
        new InterchangeGelesen(
            eingang.interchange(),
            eingang.eingang(),
            eingang.mandant(),
            umstellung,
            eingang.unb(),
            false,
            eingang.nachrichten()));

    assertThat(ergebnisse.antworten)
        .isNotEmpty()
        .allSatisfy(zeile -> assertThat(zeile.frist().toleranz()).isTrue());
  }

  @Test
  void ueberschritteneZeitIstKlaerfall() {
    var start = JETZT;
    uhr =
        new Clock() {
          private Instant jetzt = start;

          @Override
          public Instant instant() {
            jetzt = jetzt.plusSeconds(60);
            return jetzt;
          }

          @Override
          public ZoneId getZone() {
            return ZoneOffset.UTC;
          }

          @Override
          public Clock withZone(ZoneId zone) {
            return this;
          }
        };

    pruefe(gelesen(55078));

    assertThat(alle(AntwortdateiZumVersand.class)).isEmpty();
    assertThat(einziges(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class).grund())
        .isEqualTo(Klaerungsgrund.PRUEFZEIT_UEBERSCHRITTEN);
    assertThat(ergebnisse.ergebnisse)
        .singleElement()
        .extracting(Pruefergebnis::ergebnis)
        .isEqualTo(Pruefergebnis.Ergebnis.KLAERUNG);
  }

  @Test
  void utilmdOhneVorgangIstEinSyntaxfehler() {
    var text = text(55002);
    pruefe(gelesen(text.substring(0, text.indexOf("IDE+")) + "UNT+6+1'\nUNZ+1+MK55002'\n"));

    assertThat(einziges(ContrlZumVersand.class).contrl().nachrichten().getFirst().segmentfehler())
        .singleElement()
        .satisfies(fehler -> assertThat(fehler.fehlercode()).hasValue(13));
  }

  @Test
  void fehlenderPruefidentifikatorIstEinSyntaxfehler() {
    pruefe(gelesen(text(55002).replace("RFF+Z13:55002'\n", "").replace("UNT+14+1'", "UNT+13+1'")));

    assertThat(einziges(ContrlZumVersand.class).contrl().nachrichten().getFirst().segmentfehler())
        .anySatisfy(fehler -> assertThat(fehler.fehlercode()).hasValue(13));
  }

  @Test
  void msconsOhnePruefidentifikatorIstEinSyntaxfehlerUndKeinHuellfehler() {
    var gut = text(13017);
    var kopf = gut.substring(0, gut.indexOf("UNH+"));
    var nachricht = gut.substring(gut.indexOf("UNH+"), gut.indexOf("UNZ+"));
    var ohne =
        nachricht
            .replace("UNH+1+", "UNH+2+")
            .replace("RFF+Z13:13017'\n", "")
            .replace("UNT+15+1'", "UNT+14+2'");

    pruefe(gelesen(kopf + nachricht + ohne + "UNZ+2+MK13017'\n"));

    assertThat(alle(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class)).isEmpty();
    assertThat(einziges(ContrlZumVersand.class).contrl().nachrichten())
        .singleElement()
        .satisfies(antwort -> {
          assertThat(antwort.nachrichtenreferenz()).isEqualTo("2");
          assertThat(antwort.segmentfehler())
              .anySatisfy(fehler -> assertThat(fehler.fehlercode()).hasValue(13));
        });
  }

  @Test
  void zuordnungBekommtVorgangsangabenAusDemVorgang() {
    List<List<Object>> aufrufe = new ArrayList<>();
    zuordnung =
        Optional.of((mandant, pid, absender, bezug, malo, stichtag) -> {
          aufrufe.add(List.of(mandant, pid.alsText(), absender.id(), bezug, malo, stichtag));
          return new Zuordnungsbefund.Zugeordnet();
        });

    pruefe(gelesen(55078));

    assertThat(aufrufe)
        .containsExactly(
            List.of(
                "demo",
                "55078",
                "9900000000029",
                Optional.of("A55077"),
                Optional.of(new MaloId("51238696781")),
                LocalDate.of(2026, 11, 1)));
  }

  @Test
  void ohneBeginnGiltDerEmpfangstagAlsStichtag() {
    List<LocalDate> stichtage = new ArrayList<>();
    zuordnung =
        Optional.of((mandant, pid, absender, bezug, malo, stichtag) -> {
          stichtage.add(stichtag);
          return new Zuordnungsbefund.Zugeordnet();
        });

    pruefe(gelesen(text(55080).replaceAll("DTM\\+(92|93):[^']*'\n", "")));

    assertThat(stichtage)
        .isNotEmpty()
        .allSatisfy(tag -> assertThat(tag).isEqualTo(LocalDate.of(2026, 10, 5)));
  }

  @Test
  void ohneZuordnungsauskunftWirdDerVorgangAlsNichtGeprueftVermerkt() {
    pruefe(gelesen(55078));

    assertThat(ergebnisse.ergebnisse.get(1).nichtGeprueft())
        .anySatisfy(offen -> {
          assertThat(offen.bedingung()).isEmpty();
          assertThat(offen.grund()).isEqualTo("keine Zuordnungsauskunft angeschlossen");
        });
    assertThat(einziges(AntwortdateiZumVersand.class).aperaks().getFirst().dokumentenname())
        .isEqualTo("312");
  }

  @Test
  void nichtGepruefteZuordnungWirdMitIhremGrundVermerkt() {
    zuordnung =
        Optional.of((mandant, pid, absender, bezug, malo, stichtag) ->
            new Zuordnungsbefund.NichtGeprueft("Marktlokation unbekannt"));

    pruefe(gelesen(55078));

    assertThat(ergebnisse.ergebnisse.get(1).nichtGeprueft())
        .extracting(offen -> offen.grund())
        .contains("Marktlokation unbekannt");
  }

  @ParameterizedTest
  @CsvSource({
    "LESEZEIT_UEBERSCHRITTEN, LESEN_ABGEBROCHEN",
    "LESEN_FEHLGESCHLAGEN, LESEN_ABGEBROCHEN",
    "NACHRICHT_ZU_GROSS, NACHRICHT_ZU_GROSS"
  })
  void abgebrocheneDateiIstKlaerfallMitPruefergebnis(Abbruchgrund abbruch, Klaerungsgrund grund) {
    var interchange = UUID.randomUUID();

    pruefe(new InterchangeAbgebrochen(interchange, UUID.randomUUID(), "demo", EMPFANGEN, abbruch));

    assertThat(einziges(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class).grund())
        .isEqualTo(grund);
    assertThat(ergebnisse.ergebnisse)
        .singleElement()
        .satisfies(ergebnis -> {
          assertThat(ergebnis.interchange()).isEqualTo(interchange);
          assertThat(ergebnis.ergebnis()).isEqualTo(Pruefergebnis.Ergebnis.KLAERUNG);
          assertThat(ergebnis.nachrichtentyp()).isEqualTo("UNBEKANNT");
        });
    assertThat(ergebnisse.antworten)
        .singleElement()
        .satisfies(zeile -> {
          assertThat(zeile.klaerung()).contains(grund);
          assertThat(zeile.frist().faelligBis()).isEqualTo(EMPFANGEN.plusSeconds(15 * 60));
        });
    assertThat(alle(ContrlZumVersand.class)).isEmpty();
  }

  @Test
  void contrlMitFehlerAufDateiebeneBekommtKeineAntwort() {
    pruefe(
        new InterchangeUnlesbar(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "demo",
            EMPFANGEN,
            new Unb.Roh(gelesen(55078).unb().segment()),
            List.of(
                new Syntaxbefund(
                    Grund.EMPFAENGER_FALSCH, Ebene.UCI, 1, "UNB", 4, 1, Optional.empty())),
            Optional.of("CONTRL")));

    assertThat(alle(ContrlZumVersand.class)).isEmpty();
    assertThat(einziges(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class).grund())
        .isEqualTo(Klaerungsgrund.CONTRL_MIT_FEHLER);
    assertThat(ergebnisse.ergebnisse.getFirst().nachrichtentyp()).isEqualTo("CONTRL");
  }

  @Test
  void typAusDemEreignisBestimmtDieFrist() {
    pruefe(
        new InterchangeUnlesbar(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "demo",
            EMPFANGEN,
            new Unb.Roh(gelesen(13017).unb().segment()),
            List.of(
                new Syntaxbefund(
                    Grund.EMPFAENGER_FALSCH, Ebene.UCI, 1, "UNB", 4, 1, Optional.empty())),
            Optional.of("MSCONS")));

    assertThat(ergebnisse.antworten.getFirst().frist().faelligBis())
        .isEqualTo(EMPFANGEN.plusSeconds(6 * 60 * 60));
  }

  @Test
  void zeitUeberschreitungInnerhalbEinerNachrichtIstKlaerfall() {
    var stoppuhr = new Stoppuhr();
    uhr = stoppuhr;
    beimLaden = _ -> stoppuhr.vor(Duration.ofSeconds(31));

    pruefe(gelesen(55078));

    assertThat(alle(AntwortdateiZumVersand.class)).isEmpty();
    assertThat(einziges(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class).grund())
        .isEqualTo(Klaerungsgrund.PRUEFZEIT_UEBERSCHRITTEN);
  }

  @Test
  void zeitUeberschreitungZwischenNachrichtenIstKlaerfall() {
    var stoppuhr = new Stoppuhr();
    uhr = stoppuhr;
    beimLaden = _ -> stoppuhr.vor(Duration.ofSeconds(31));
    var gut = text(13017);
    var kopf = gut.substring(0, gut.indexOf("UNH+"));
    var nachricht = gut.substring(gut.indexOf("UNH+"), gut.indexOf("UNZ+"));
    var ohneUns = nachricht.replace("UNS+D'\n", "").replace("UNT+15+1'", "UNT+14+1'");

    pruefe(
        gelesen(
            kopf
                + ohneUns
                + nachricht.replace("UNH+1+", "UNH+2+").replace("UNT+15+1'", "UNT+15+2'")
                + "UNZ+2+MK13017'\n"));

    assertThat(alle(ContrlZumVersand.class)).isEmpty();
    assertThat(einziges(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class).grund())
        .isEqualTo(Klaerungsgrund.PRUEFZEIT_UEBERSCHRITTEN);
  }

  @Test
  void zeitUeberschreitungVorDerZuordnungIstKlaerfall() {
    var stoppuhr = new Stoppuhr();
    uhr = stoppuhr;
    zuordnung =
        Optional.of((mandant, pid, absender, bezug, malo, stichtag) -> {
          stoppuhr.vor(Duration.ofSeconds(31));
          return new Zuordnungsbefund.Zugeordnet();
        });

    pruefe(gelesen(dreiVorgaenge()));

    assertThat(alle(AntwortdateiZumVersand.class)).isEmpty();
    assertThat(einziges(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class).grund())
        .isEqualTo(Klaerungsgrund.PRUEFZEIT_UEBERSCHRITTEN);
  }

  @Test
  void knappUnterDerPruefzeitWirdGeantwortet() {
    var stoppuhr = new Stoppuhr();
    uhr = stoppuhr;
    zuordnung =
        Optional.of((mandant, pid, absender, bezug, malo, stichtag) -> {
          stoppuhr.vor(Duration.ofMillis(9_900));
          return new Zuordnungsbefund.Zugeordnet();
        });

    pruefe(gelesen(dreiVorgaenge()));

    assertThat(alle(PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung.class)).isEmpty();
    assertThat(einziges(AntwortdateiZumVersand.class).aperaks()).hasSize(3);
  }

  @Test
  @Tag("last")
  void contrlMeldetJeNachrichtHoechstens99Befunde() {
    var gut = text(13025);
    var kopf = gut.substring(0, gut.indexOf("UNH+"));
    var nachricht = gut.substring(gut.indexOf("UNH+"), gut.indexOf("UNT+"));
    var fuellung = "ABC'".repeat(200_000);
    var zweite = nachricht.replace("UNH+1+", "UNH+2+");

    pruefe(
        gelesen(
            kopf
                + nachricht
                + fuellung
                + "UNT+200017+1'\n"
                + zweite
                + fuellung
                + "UNT+200017+2'\nUNZ+2+MK13025'\n"));

    var contrl = einziges(ContrlZumVersand.class).contrl();
    assertThat(contrl.nachrichten())
        .hasSize(2)
        .allSatisfy(antwort -> assertThat(antwort.segmentfehler()).hasSize(99));
  }

  private static String dreiVorgaenge() {
    var text = text(55078);
    var kopf = text.substring(0, text.indexOf("IDE+"));
    var vorgang = text.substring(text.indexOf("IDE+"), text.indexOf("UNT+"));
    return kopf
        + vorgang.replace("V55078", "V1")
        + vorgang.replace("V55078", "V2")
        + vorgang.replace("V55078", "V3")
        + "UNT+57+1'\nUNZ+1+MK55078'\n";
  }

  private static final class Stoppuhr extends Clock {

    private Instant jetzt = JETZT;

    void vor(Duration dauer) {
      jetzt = jetzt.plus(dauer);
    }

    @Override
    public Instant instant() {
      return jetzt;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }
  }

  private InterchangeGelesen contrl(Contrl.Aktion aktion, String kennung) {
    return contrl(aktion, kennung, List.of(), UnaryOperator.identity());
  }

  private InterchangeGelesen contrl(
      Contrl.Aktion aktion,
      String kennung,
      List<Contrl.Nachrichtenantwort> nachrichten,
      UnaryOperator<String> aenderung) {
    var partner = new MarktpartnerId("9900000000029", Vergabestelle.BDEW);
    var wir = new MarktpartnerId("9900000000011", Vergabestelle.BDEW);
    var bestaetigung =
        new Testnachrichten(EMPFANGEN.minusSeconds(60)).bestaetigung("MK1", wir, partner);
    var antwort = bestaetigung.antwort();
    var nachricht =
        new Contrl(
            bestaetigung.kopf(),
            new Contrl.Uebertragungsdateiantwort(
                antwort.datenaustauschreferenz(),
                antwort.absender(),
                antwort.empfaenger(),
                aktion,
                aktion == Contrl.Aktion.ZURUECKGEWIESEN ? OptionalInt.of(7) : OptionalInt.empty(),
                Optional.empty(),
                Optional.empty()),
            nachrichten);
    var text =
        new String(
            new Testinterchange(new Testkennungen(5), EMPFANGEN.minusSeconds(60))
                .bytes(partner, wir, nachricht),
            StandardCharsets.ISO_8859_1);
    return gelesen(aenderung.apply(text.replace("CONTRL:D:3:UN:2.0b", kennung)));
  }

  private static String ohneSchablone() {
    return WAHL.gueltig(JETZT).orElseThrow().pruefidentifikatoren().angaben().stream()
        .filter(angabe ->
            angabe.typ().equals("UTILMD") && angabe.empfaengerLieferant() && !angabe.schablone())
        .findFirst()
        .orElseThrow()
        .pid()
        .alsText();
  }

  private void pruefe(Object ereignis) {
    var pruefen =
        new InterchangePruefen(
            WAHL,
            new Eingangsbewertung(WAHL, zuordnung, uhr, Duration.ofSeconds(30)),
            (mandant, nachricht) -> {
              beimLaden.accept(nachricht);
              return rohlinge.get(nachricht);
            },
            ergebnisse,
            ereignisse::add,
            KALENDER,
            uhr);
    switch (ereignis) {
      case InterchangeGelesen gelesen -> pruefen.gelesen(gelesen);
      case InterchangeUnlesbar unlesbar -> pruefen.unlesbar(unlesbar);
      case InterchangeAbgebrochen abgebrochen -> pruefen.abgebrochen(abgebrochen);
      default -> throw new IllegalArgumentException();
    }
  }

  private InterchangeGelesen gelesen(int pid) {
    return gelesen(text(pid));
  }

  private InterchangeGelesen gelesen(String text) {
    try (var leser =
        new InterchangeLeser(
            new ByteArrayInputStream(text.getBytes(StandardCharsets.ISO_8859_1)))) {
      List<GeleseneNachricht> nachrichten = new ArrayList<>();
      var sammler = new Nachrichtensammler(leser);
      int position = 1;
      while (sammler.hasNext()) {
        var rohling = sammler.next();
        var id = UUID.randomUUID();
        rohlinge.put(id, rohling);
        nachrichten.add(
            new GeleseneNachricht(
                id, position++, rohling.kopf().kennung(), rohling.kopf().referenz(), List.of()));
      }
      return new InterchangeGelesen(
          UUID.nameUUIDFromBytes(text.getBytes(StandardCharsets.UTF_8)),
          UUID.randomUUID(),
          "demo",
          EMPFANGEN,
          new Unb.Gelesen(leser.kopf(), leser.unb().segment()),
          false,
          nachrichten);
    }
  }

  private static String text(int pid) {
    try (var datei =
        InterchangePruefenTest.class.getResourceAsStream("/pruefung/nachrichten/" + pid + ".edi")) {
      return new String(datei.readAllBytes(), StandardCharsets.ISO_8859_1);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private <T> List<T> alle(Class<T> art) {
    return ereignisse.stream().filter(art::isInstance).map(art::cast).toList();
  }

  private <T> T einziges(Class<T> art) {
    assertThat(alle(art)).as(art.getSimpleName()).hasSize(1);
    return alle(art).getFirst();
  }

  private static final class FakeErgebnisse implements Pruefergebnisse {

    private final List<Pruefergebnis> ergebnisse = new ArrayList<>();
    private final List<Antwortzeile> antworten = new ArrayList<>();
    private final Set<String> schluessel = new HashSet<>();

    @Override
    public boolean anlegen(Pruefergebnis ergebnis) {
      if (!schluessel.add(ergebnis.interchange() + "/" + ergebnis.nachricht())) {
        return false;
      }
      ergebnisse.add(ergebnis);
      return true;
    }

    @Override
    public void anlegen(Antwortzeile antwort) {
      antworten.add(antwort);
    }
  }
}
