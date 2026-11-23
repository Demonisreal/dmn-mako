package de.dmnsoftware.edifact.testdaten;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.nachricht.Nachricht;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class MesswertnachrichtenTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:42Z");
  private static final Instant TAG = Instant.parse("2026-11-21T23:00:00Z");

  private final Testkennungen kennungen = new Testkennungen(13017);
  private final MarktpartnerId msb = kennungen.codenummer();
  private final MarktpartnerId lieferant = kennungen.codenummer();
  private final Messwertnachrichten nachrichten = new Messwertnachrichten(kennungen, JETZT);
  private final Testinterchange interchange =
      new Testinterchange(kennungen, Instant.parse("2026-11-23T08:16:00Z"));

  @Test
  void zaehlerstaendeMitHochUndNiedertarif() {
    var melo = kennungen.melo();
    var stand =
        nachrichten.zaehlerstaende(
            msb,
            lieferant,
            melo,
            "1ESY1160123456",
            TAG,
            LocalDate.of(2026, 11, 21),
            new BigDecimal("4711.0"),
            new BigDecimal("815.5"));

    var reihe = stand.messreihen().getFirst();
    assertThat(stand.pruefidentifikator()).isEqualTo(new Pruefidentifikator(13017));
    assertThat(stand.nachrichtendatum()).isEqualTo(Instant.parse("2026-11-23T08:15:00Z"));
    assertThat(reihe.meldepunkt()).contains(melo);
    assertThat(reihe.geraetenummer()).contains("1ESY1160123456");
    assertThat(reihe.uebertragungszeitraum()).isEmpty();
    assertThat(reihe.positionen())
        .extracting(Mscons.Position::kennzahl)
        .containsExactly(Messwertnachrichten.OBIS_HOCHTARIF, Messwertnachrichten.OBIS_NIEDERTARIF);
    assertThat(reihe.positionen())
        .flatExtracting(Mscons.Position::werte)
        .allSatisfy(wert -> {
          assertThat(wert.zeit()).isEqualTo(new Mscons.Nutzungszeitpunkt(TAG));
          assertThat(wert.ablesung()).contains(new Mscons.Ablesedatum(LocalDate.of(2026, 11, 21)));
        });
    assertThat(lies(interchange.bytes(msb, lieferant, stand))).containsExactly(stand);
  }

  @Test
  void lastgangDerMesslokationMitZweiKennzahlen() {
    var lastgang =
        nachrichten.lastgangMesslokation(
            msb,
            lieferant,
            kennungen.melo(),
            TAG,
            List.of(new BigDecimal("1.250"), new BigDecimal("0.875")),
            List.of(BigDecimal.ZERO, new BigDecimal("0.125")));

    var reihe = lastgang.messreihen().getFirst();
    assertThat(lastgang.pruefidentifikator()).isEqualTo(new Pruefidentifikator(13018));
    assertThat(reihe.uebertragungszeitraum())
        .contains(new Mscons.Messperiode(TAG, TAG.plusSeconds(1800)));
    assertThat(reihe.positionen())
        .extracting(Mscons.Position::kennzahl)
        .containsExactly(Messwertnachrichten.OBIS_BEZUG, Messwertnachrichten.OBIS_EINSPEISUNG);
    assertThat(reihe.positionen().getLast().werte())
        .extracting(Mscons.Messwert::zeit)
        .containsExactly(
            new Mscons.Messperiode(TAG, TAG.plusSeconds(900)),
            new Mscons.Messperiode(TAG.plusSeconds(900), TAG.plusSeconds(1800)));
    assertThat(lies(interchange.bytes(msb, lieferant, lastgang))).containsExactly(lastgang);
  }

  @Test
  void lastgangDerMarktlokationMitErsatzwertVorlaeufigemUndKorrigiertemWert() {
    var werte =
        List.of(
            nachrichten.viertelstunde(TAG, new BigDecimal("1.250")),
            nachrichten.ersatzwert(TAG.plusSeconds(900), new BigDecimal("1.000")),
            nachrichten.vorlaeufig(TAG.plusSeconds(1800), new BigDecimal("0.500")),
            nachrichten.korrigiert(TAG.plusSeconds(2700), new BigDecimal("0.750"), "Z81"));
    var lastgang = nachrichten.lastgangMarktlokation(msb, lieferant, kennungen.malo(), werte);

    assertThat(lastgang.pruefidentifikator()).isEqualTo(new Pruefidentifikator(13025));
    assertThat(lastgang.dokumentenname()).isEqualTo("Z48");
    assertThat(lastgang.messreihen().getFirst().uebertragungszeitraum())
        .contains(new Mscons.Messperiode(TAG, TAG.plusSeconds(3600)));
    assertThat(lastgang.messreihen().getFirst().positionen().getFirst().werte())
        .extracting(Mscons.Messwert::status, wert -> wert.statusangaben().size())
        .containsExactly(
            tuple(Mscons.Messwertstatus.WAHRER_WERT, 0),
            tuple(Mscons.Messwertstatus.ERSATZWERT, 2),
            tuple(Mscons.Messwertstatus.VORLAEUFIGER_WERT, 0),
            tuple(Mscons.Messwertstatus.WAHRER_WERT, 1));
    assertThat(lies(interchange.bytes(msb, lieferant, lastgang))).containsExactly(lastgang);
  }

  @Test
  void energiemengeTraegtKonfigurationsIdUndZeitraumJeWert() {
    var ende = Instant.parse("2026-11-30T23:00:00Z");
    var menge =
        nachrichten.energiemenge(
            msb, lieferant, kennungen.malo(), "K-4711", TAG, ende, new BigDecimal("312.4"));

    var reihe = menge.messreihen().getFirst();
    assertThat(menge.pruefidentifikator()).isEqualTo(new Pruefidentifikator(13019));
    assertThat(reihe.uebertragungszeitraum()).isEmpty();
    assertThat(reihe.konfigurationsId()).contains("K-4711");
    assertThat(reihe.positionen().getFirst().werte().getFirst().zeit())
        .isEqualTo(new Mscons.Messperiode(TAG, ende));
    assertThat(lies(interchange.bytes(msb, lieferant, menge))).containsExactly(menge);
  }

  @Test
  void stornoVerweistAufDasOriginalOhneMeldepunkt() {
    var original =
        nachrichten.energiemenge(
            msb,
            lieferant,
            kennungen.malo(),
            "K-4711",
            TAG,
            TAG.plusSeconds(86_400),
            BigDecimal.TEN);

    var storno = nachrichten.um(JETZT.plusSeconds(3600)).storno(original);

    assertThat(storno.pruefidentifikator()).isEqualTo(new Pruefidentifikator(13006));
    assertThat(storno.nachrichtenfunktion()).isEqualTo("1");
    assertThat(storno.dokumentenname()).isEqualTo(original.dokumentenname());
    assertThat(storno.stornoreferenz()).contains(original.dokumentennummer());
    assertThat(storno.dokumentennummer()).isNotEqualTo(original.dokumentennummer());
    assertThat(storno.nachrichtendatum()).isEqualTo(Instant.parse("2026-11-23T09:15:00Z"));
    assertThat(storno.absender()).isEqualTo(msb);
    assertThat(storno.messreihen().getFirst().meldepunkt()).isEmpty();
    assertThat(storno.messreihen().getFirst().positionen()).isEmpty();
    assertThat(lies(interchange.bytes(msb, lieferant, storno))).containsExactly(storno);
  }

  @Test
  void gleicheSaatErgibtDieselbenNachrichten() {
    var erste = new Testkennungen(7);
    var zweite = new Testkennungen(7);

    var lastgang =
        new Messwertnachrichten(erste, JETZT)
            .lastgangMarktlokation(
                msb, lieferant, erste.malo(), TAG, List.of(BigDecimal.ONE, BigDecimal.TWO));
    var nochmal =
        new Messwertnachrichten(zweite, JETZT)
            .lastgangMarktlokation(
                msb, lieferant, zweite.malo(), TAG, List.of(BigDecimal.ONE, BigDecimal.TWO));

    assertThat(nochmal).isEqualTo(lastgang);
    assertThat(
            lastgang.messreihen().getFirst().positionen().getFirst().werte().getFirst().einheit())
        .isEqualTo(Optional.of("KWH"));
  }

  private static List<Nachricht> lies(byte[] bytes) {
    var leser = new InterchangeLeser(new ByteArrayInputStream(bytes));
    var nachrichtenleser = new Nachrichtenleser(leser.trennzeichen());
    var gelesen = new ArrayList<Nachricht>();
    new Nachrichtensammler(leser)
        .forEachRemaining(rohling -> gelesen.add(nachrichtenleser.lesen(rohling)));
    return gelesen;
  }
}
