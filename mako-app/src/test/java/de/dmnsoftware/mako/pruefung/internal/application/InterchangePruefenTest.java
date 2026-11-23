package de.dmnsoftware.mako.pruefung.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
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
import de.dmnsoftware.mako.edifact.api.AntwortdateiZumVersand;
import de.dmnsoftware.mako.edifact.api.ContrlZumVersand;
import de.dmnsoftware.mako.edifact.api.GeleseneNachricht;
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
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversionswahl;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

class InterchangePruefenTest {

  private static final Formatversionswahl WAHL =
      new Formatversionswahl(
          new YamlRegelwerkLader(new PathMatchingResourcePatternResolver())
              .lade(List.of("classpath*:regeln/")));
  private static final Instant JETZT = Instant.parse("2026-10-05T09:20:00Z");
  private static final Instant EMPFANGEN = Instant.parse("2026-10-05T09:16:00Z");

  private final Map<UUID, Nachrichtenrohling> rohlinge = new HashMap<>();
  private final List<Object> ereignisse = new ArrayList<>();
  private final FakeErgebnisse ergebnisse = new FakeErgebnisse();
  private Zuordnungsauskunft zuordnung =
      (mandant, pid, absender, bezug, malo, stichtag) ->
          new Zuordnungsbefund.NichtGeprueft("Etappe 4");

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
          assertThat(zeile.faelligBis()).isEqualTo(EMPFANGEN.plusSeconds(45 * 60));
          assertThat(zeile.auftrag()).isEqualTo(antwort.auftrag());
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
        (mandant, pid, absender, bezug, malo, stichtag) ->
            new Zuordnungsbefund.NichtZugeordnet("Z33");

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
    assertThat(ergebnisse.antworten.getFirst().faelligBis())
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
            List.of()));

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
                    Grund.EMPFAENGER_FALSCH, Ebene.UCI, 1, "UNB", 4, 1, Optional.empty()))));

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
                    Grund.WERT_UNGUELTIG, Ebene.UCD, 6, "DTM", 2, 2, Optional.of(bezug)))));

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
                    Grund.UNERWARTETES_SEGMENT, Ebene.UCS, 3, "UCI", 0, 0, Optional.of(bezug)))));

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
  void msconsWirdAlsGanzeNachrichtBestaetigt() {
    pruefe(gelesen(13017));

    assertThat(einziges(AntwortdateiZumVersand.class).aperaks())
        .singleElement()
        .satisfies(aperak -> assertThat(aperak.bezugVorgang()).isEmpty());
    assertThat(ergebnisse.antworten.getFirst().faelligBis())
        .isEqualTo(Instant.parse("2026-10-06T10:00:00Z"));
  }

  private void pruefe(Object ereignis) {
    var pruefen =
        new InterchangePruefen(
            WAHL,
            zuordnung,
            rohlinge::get,
            ergebnisse,
            ereignisse::add,
            Werktagsdateien.laden(),
            Clock.fixed(JETZT, ZoneOffset.UTC));
    switch (ereignis) {
      case InterchangeGelesen gelesen -> pruefen.gelesen(gelesen);
      case InterchangeUnlesbar unlesbar -> pruefen.unlesbar(unlesbar);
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
