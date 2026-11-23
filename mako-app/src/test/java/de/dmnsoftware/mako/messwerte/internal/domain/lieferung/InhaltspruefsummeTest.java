package de.dmnsoftware.mako.messwerte.internal.domain.lieferung;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import de.dmnsoftware.edifact.testdaten.Messwertnachrichten;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class InhaltspruefsummeTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:00Z");
  private static final Instant TAG = Instant.parse("2026-11-21T23:00:00Z");

  private final Testkennungen kennungen = new Testkennungen(4242);
  private final Messwertnachrichten nachrichten = new Messwertnachrichten(kennungen, JETZT);

  @Test
  void unaUndNachrichtenreferenzAendernDiePruefsummeNicht() {
    var msb = kennungen.codenummer();
    var lieferant = kennungen.codenummer();
    var lastgang =
        nachrichten.lastgangMarktlokation(
            msb, lieferant, kennungen.malo(), TAG, List.of(new BigDecimal("1.5"), BigDecimal.ONE));
    var bytes =
        new Testinterchange(kennungen, JETZT)
            .mitTrennzeichen(Trennzeichen.ausUna(":+,? '"))
            .bytes(msb, lieferant, lastgang);
    var leser = new InterchangeLeser(new ByteArrayInputStream(bytes));
    var gelesen =
        (Mscons)
            new Nachrichtenleser(leser.trennzeichen()).lesen(new Nachrichtensammler(leser).next());
    var andereReferenz =
        new Mscons(
            new Nachrichtenkopf("ANDERS7", Nachrichtenkennung.MSCONS),
            lastgang.dokumentenname(),
            lastgang.dokumentennummer(),
            lastgang.nachrichtenfunktion(),
            lastgang.nachrichtendatum(),
            lastgang.pruefidentifikator(),
            lastgang.absender(),
            lastgang.empfaenger(),
            lastgang.messreihen());

    assertThat(Inhaltspruefsumme.von(gelesen)).isEqualTo(Inhaltspruefsumme.von(lastgang));
    assertThat(Inhaltspruefsumme.von(andereReferenz)).isEqualTo(Inhaltspruefsumme.von(lastgang));
  }

  @Test
  void andererWertAendertDiePruefsumme() {
    var msb = kennungen.codenummer();
    var lieferant = kennungen.codenummer();
    var malo = kennungen.malo();
    var eins =
        nachrichten.lastgangMarktlokation(msb, lieferant, malo, TAG, List.of(BigDecimal.ONE));
    var zwei =
        nachrichten.lastgangMarktlokation(msb, lieferant, malo, TAG, List.of(BigDecimal.TWO));

    assertThat(Inhaltspruefsumme.von(eins))
        .matches("[0-9a-f]{64}")
        .isNotEqualTo(Inhaltspruefsumme.von(zwei));
  }
}
