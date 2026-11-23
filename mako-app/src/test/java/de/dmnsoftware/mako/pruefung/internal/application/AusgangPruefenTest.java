package de.dmnsoftware.mako.pruefung.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.pruefung.api.Ausgangsbefund;
import de.dmnsoftware.mako.pruefung.internal.adapter.regeln.YamlRegelwerkLader;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversionswahl;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

class AusgangPruefenTest {

  private static final Instant JETZT = Instant.parse("2026-10-05T09:15:00Z");
  private static final MarktpartnerId WIR = new MarktpartnerId("9900000000011", Vergabestelle.BDEW);
  private static final MarktpartnerId NETZ =
      new MarktpartnerId("9900000000029", Vergabestelle.BDEW);
  private static final Instant ENDE = Instant.parse("2026-10-31T23:00:00Z");
  private static final List<Utilmd.Antwortstatus> STATUS =
      List.of(new Utilmd.Antwortstatus("A01", "E_0624"));

  private final AusgangPruefen pruefen =
      new AusgangPruefen(
          new Formatversionswahl(
              new YamlRegelwerkLader(new PathMatchingResourcePatternResolver())
                  .lade(List.of("classpath*:regeln/"))));

  @Test
  void bestaetigungDerBeendigungIstFehlerfrei() {
    var befund = pruefen.pruefe("demo", antwort(55011, Optional.of(ENDE), STATUS));

    assertThat(befund).isInstanceOf(Ausgangsbefund.Fehlerfrei.class);
    assertThat(((Ausgangsbefund.Fehlerfrei) befund).regelstand()).startsWith("2026-10-01@");
  }

  @Test
  void ablehnungDerBeendigungIstFehlerfrei() {
    assertThat(pruefen.pruefe("demo", antwort(55012, Optional.empty(), STATUS)))
        .isInstanceOf(Ausgangsbefund.Fehlerfrei.class);
  }

  @Test
  void bestaetigungOhneEndeFehltEineMussangabe() {
    assertThat(verstoesse(antwort(55011, Optional.empty(), STATUS)))
        .anySatisfy(verstoss -> {
          assertThat(verstoss.fehlercode()).isEqualTo("Z29");
          assertThat(verstoss.fehlerort()).containsExactly("Ende zum");
        });
  }

  @Test
  void ablehnungOhneStatusFehltEineMussangabe() {
    assertThat(verstoesse(antwort(55012, Optional.empty(), List.of())))
        .anySatisfy(verstoss -> assertThat(verstoss.fehlercode()).isEqualTo("Z29"));
  }

  @Test
  void anmeldungAusDemTypisiertenModellIstFehlerfrei() {
    var anmeldung =
        new Testnachrichten(JETZT).anmeldung(WIR, NETZ, MaloId.mitPruefziffer("5123869678"), ENDE);

    assertThat(pruefen.pruefe("demo", anmeldung)).isInstanceOf(Ausgangsbefund.Fehlerfrei.class);
  }

  @Test
  void syntaxbefundeUndAhbVerstoesseSindUnterscheidbar() {
    var ohneVorgaenge = antwort(55011, Optional.of(ENDE), STATUS);
    var unvollstaendig =
        new Utilmd(
            ohneVorgaenge.kopf(),
            ohneVorgaenge.kategorie(),
            ohneVorgaenge.dokumentennummer(),
            ohneVorgaenge.nachrichtendatum(),
            ohneVorgaenge.absender(),
            ohneVorgaenge.empfaenger(),
            List.of());

    assertThat(verstoesse(unvollstaendig))
        .isNotEmpty()
        .allSatisfy(verstoss -> {
          assertThat(verstoss.art()).isEqualTo(Ausgangsbefund.Art.SYNTAX);
          assertThat(verstoss.fehlercode()).isEqualTo("13");
          assertThat(verstoss.fehlerort()).containsExactly("IDE an Stelle 5");
        });
    assertThat(verstoesse(antwort(55011, Optional.empty(), STATUS)))
        .allSatisfy(verstoss -> assertThat(verstoss.art()).isEqualTo(Ausgangsbefund.Art.AHB));
  }

  @Test
  void pidOhneSchabloneIstEinBefundUndKeinAbbruch() {
    var ohneSchablone = pruefen.pruefe("demo", antwort(55600, Optional.of(ENDE), STATUS));

    assertThat(ohneSchablone).isInstanceOf(Ausgangsbefund.Fehlerhaft.class);
    assertThat(((Ausgangsbefund.Fehlerhaft) ohneSchablone).verstoesse())
        .singleElement()
        .satisfies(verstoss -> {
          assertThat(verstoss.art()).isEqualTo(Ausgangsbefund.Art.OHNE_SCHABLONE);
          assertThat(verstoss.fehlerort()).containsExactly("Keine Schablone für 55600");
        });
  }

  private List<Ausgangsbefund.Ausgangsverstoss> verstoesse(Utilmd utilmd) {
    var befund = pruefen.pruefe("demo", utilmd);
    assertThat(befund).isInstanceOf(Ausgangsbefund.Fehlerhaft.class);
    return ((Ausgangsbefund.Fehlerhaft) befund).verstoesse();
  }

  private static Utilmd antwort(
      int pid, Optional<Instant> ende, List<Utilmd.Antwortstatus> status) {
    return new Utilmd(
        new Nachrichtenkopf("1", Nachrichtenkennung.UTILMD),
        "E02",
        "D" + pid,
        JETZT,
        WIR,
        NETZ,
        List.of(
            new Utilmd.Vorgang(
                "V" + pid,
                new Pruefidentifikator(pid),
                Optional.empty(),
                ende,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.of(new Utilmd.Transaktionsgrund("E01", Optional.empty())),
                status,
                Optional.empty(),
                List.of(MaloId.mitPruefziffer("5123869678")),
                List.of(),
                Optional.of("V55010"),
                List.of(),
                List.of())));
  }
}
