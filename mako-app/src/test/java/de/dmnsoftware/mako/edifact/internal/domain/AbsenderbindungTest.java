package de.dmnsoftware.mako.edifact.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Ebene;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.edifact.api.Abbruchgrund;
import de.dmnsoftware.mako.edifact.api.Syntaxbefund;
import de.dmnsoftware.mako.edifact.api.Unb;
import de.dmnsoftware.mako.transport.api.Kanal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AbsenderbindungTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:00Z");
  private static final Einlesung ABGEBROCHEN =
      new Einlesung.Abgebrochen(Abbruchgrund.ABSENDER_NICHT_IM_KANAL);

  private final Testkennungen kennungen = new Testkennungen(41);
  private final Interchangekopf kopf =
      new Interchangekopf(
          kennungen.codenummer(), kennungen.codenummer(), JETZT, "R1", Optional.empty(), false);
  private final Einlesung gelesen =
      new Einlesung.Gelesen(kopf, kopf.alsUnb(), new byte[0], List.of());

  @Test
  void ohneKanalBleibtDieEinlesungUnveraendert() {
    assertThat(Absenderbindung.pruefen(gelesen, Optional.empty())).isSameAs(gelesen);
  }

  @Test
  void absenderAusDemKanalGehtDurch() {
    var kanal = new Kanal("nb", Set.of(kopf.absender().id()));

    assertThat(Absenderbindung.pruefen(gelesen, Optional.of(kanal))).isSameAs(gelesen);
  }

  @Test
  void fremderAbsenderBrichtVorDemSpeichernAb() {
    var kanal = new Kanal("nb", Set.of("9900000000011"));

    assertThat(Absenderbindung.pruefen(gelesen, Optional.of(kanal))).isEqualTo(ABGEBROCHEN);
  }

  @Test
  void auchEineUnlesbareDateiMitFremdemAbsenderBekommtKeineAntwort() {
    var unb =
        new Segment("UNB", Datenelement.of("UNOC", "3"), Datenelement.of("9900000000029", "500"));
    var unlesbar = new Einlesung.Unlesbar(new Unb.Roh(unb), befund(), Optional.empty());
    var kanal = new Kanal("nb", Set.of("9900000000011"));

    assertThat(Absenderbindung.pruefen(unlesbar, Optional.of(kanal))).isEqualTo(ABGEBROCHEN);
    assertThat(
            Absenderbindung.pruefen(
                unlesbar, Optional.of(new Kanal("nb", Set.of("9900000000029")))))
        .isSameAs(unlesbar);
  }

  @Test
  void ohneLesbarenAbsenderEntscheidetDiePruefung() {
    var unlesbar =
        new Einlesung.Unlesbar(new Unb.Unbrauchbar("kein UNB"), befund(), Optional.empty());
    var kanal = new Kanal("nb", Set.of("9900000000011"));

    assertThat(Absenderbindung.pruefen(unlesbar, Optional.of(kanal))).isSameAs(unlesbar);
    var abgebrochen = new Einlesung.Abgebrochen(Abbruchgrund.LESEZEIT_UEBERSCHRITTEN);
    assertThat(Absenderbindung.pruefen(abgebrochen, Optional.of(kanal))).isSameAs(abgebrochen);
  }

  private static Syntaxbefund befund() {
    return new Syntaxbefund(Grund.WERT_UNGUELTIG, Ebene.UCI, 1, "UNB", 1, 1, Optional.empty());
  }
}
