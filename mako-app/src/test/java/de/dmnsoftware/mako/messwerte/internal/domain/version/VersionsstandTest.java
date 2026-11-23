package de.dmnsoftware.mako.messwerte.internal.domain.version;

import static de.dmnsoftware.mako.messwerte.internal.domain.wert.Messwertstatus.ERSATZWERT;
import static de.dmnsoftware.mako.messwerte.internal.domain.wert.Messwertstatus.VORLAEUFIG;
import static de.dmnsoftware.mako.messwerte.internal.domain.wert.Messwertstatus.WAHR;
import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Messwertstatus;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class VersionsstandTest {

  private static final Instant T0 = Instant.parse("2026-11-21T23:00:00Z");
  private static final Instant T1 = T0.plusSeconds(900);
  private static final Instant V1 = Instant.parse("2026-11-22T08:00:00Z");
  private static final Instant V2 = Instant.parse("2026-11-23T08:00:00Z");
  private static final Instant V3 = Instant.parse("2026-11-24T08:00:00Z");
  private static final UUID ERSTE = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID ZWEITE = UUID.fromString("00000000-0000-0000-0000-000000000002");

  @Test
  void ohneUeberschneidungIstDieLieferungNeu() {
    var stand = new Versionsstand(List.of(version(T0, V1, WAHR, "1.0", 1, ERSTE)));

    assertThat(stand.entscheiden(V2, List.of(wert(T1, WAHR, "2.0"))))
        .isEqualTo(new Versionsentscheidung.Neu());
  }

  @Test
  void hoehereVersionMitZulaessigemWechselIstKorrektur() {
    var stand = new Versionsstand(List.of(version(T0, V1, VORLAEUFIG, "1.0", 1, ERSTE)));

    assertThat(stand.entscheiden(V2, List.of(wert(T0, WAHR, "1.5"), wert(T1, WAHR, "2.0"))))
        .isEqualTo(new Versionsentscheidung.Korrektur(List.of()));
  }

  @Test
  void wahrAufWahrOhneKorrekturgrundIstKorrekturMitHinweis() {
    var stand =
        new Versionsstand(
            List.of(
                version(T0, V1, WAHR, "1.0", 1, ERSTE), version(T1, V1, WAHR, "1.0", 1, ERSTE)));

    var entscheidung =
        stand.entscheiden(
            V2,
            List.of(
                new Viertelstundenwert(
                    T0, WAHR, new BigDecimal("1.5"), List.of(new Zusatzangabe(T0, "Z33", "Z86"))),
                new Viertelstundenwert(
                    T1, WAHR, new BigDecimal("2.0"), List.of(new Zusatzangabe(T1, "Z34", "Z81")))));

    assertThat(entscheidung).isEqualTo(new Versionsentscheidung.Korrektur(List.of(T0)));
  }

  @Test
  void hoehereVersionAufVorlaeufigIstUnzulaessig() {
    var stand = new Versionsstand(List.of(version(T0, V1, WAHR, "1.0", 1, ERSTE)));

    assertThat(stand.entscheiden(V2, List.of(wert(T0, VORLAEUFIG, "1.5"))))
        .isEqualTo(new Versionsentscheidung.Unzulaessig(ERSTE, T0));
  }

  @Test
  void unzulaessigerWechselNenntDieNachrichtDerAktuellenVersion() {
    var stand =
        new Versionsstand(
            List.of(
                version(T0, V1, WAHR, "1.0", 1, ERSTE),
                version(T0, V2, ERSATZWERT, "1.1", 2, ZWEITE)));

    assertThat(stand.entscheiden(V3, List.of(wert(T0, VORLAEUFIG, "1.5"))))
        .isEqualTo(new Versionsentscheidung.Unzulaessig(ZWEITE, T0));
  }

  @Test
  void aeltereVersionIstVerspaetetUndBleibtOhneBefundWennDieWechselPassen() {
    var stand = new Versionsstand(List.of(version(T0, V2, WAHR, "1.0", 2, ZWEITE)));

    assertThat(stand.entscheiden(V1, List.of(wert(T0, VORLAEUFIG, "0.9"))))
        .isEqualTo(new Versionsentscheidung.VerspaeteteVersion(List.of(), List.of()));
    assertThat(stand.aktuell(T0)).map(Wertversion::version).contains(V2);
  }

  @Test
  void verspaeteteVersionMitUnzulaessigemWechselZumNachfolgerWirdGemeldet() {
    var stand = new Versionsstand(List.of(version(T0, V3, VORLAEUFIG, "1.0", 3, ZWEITE)));

    assertThat(stand.entscheiden(V2, List.of(wert(T0, WAHR, "0.9"))))
        .isEqualTo(new Versionsentscheidung.VerspaeteteVersion(List.of(T0), List.of()));
  }

  @Test
  void verspaeteteVersionMitUnzulaessigemWechselVomVorgaengerWirdGemeldet() {
    var stand =
        new Versionsstand(
            List.of(
                version(T0, V1, WAHR, "1.0", 1, ERSTE), version(T0, V3, WAHR, "1.2", 3, ZWEITE)));

    assertThat(stand.entscheiden(V2, List.of(wert(T0, VORLAEUFIG, "1.1"))))
        .isEqualTo(new Versionsentscheidung.VerspaeteteVersion(List.of(T0), List.of()));
  }

  @Test
  void gleicheVersionMitGleichemInhaltIstDublette() {
    var stand =
        new Versionsstand(
            List.of(
                version(T0, V1, WAHR, "1.0", 7, ERSTE), version(T1, V1, WAHR, "2.0", 7, ERSTE)));

    assertThat(stand.entscheiden(V1, List.of(wert(T0, WAHR, "1.00"), wert(T1, WAHR, "2"))))
        .isEqualTo(new Versionsentscheidung.Dublette(7, ERSTE));
  }

  @Test
  void gleicheVersionMitAnderemWertIstWiderspruch() {
    var stand = new Versionsstand(List.of(version(T0, V1, WAHR, "1.0", 7, ERSTE)));

    assertThat(stand.entscheiden(V1, List.of(wert(T0, WAHR, "1.1"))))
        .isEqualTo(new Versionsentscheidung.Widerspruch(ERSTE));
  }

  @Test
  void gleicheVersionMitAnderemStatusIstWiderspruch() {
    var stand = new Versionsstand(List.of(version(T0, V1, WAHR, "1.0", 7, ERSTE)));

    assertThat(stand.entscheiden(V1, List.of(wert(T0, ERSATZWERT, "1.0"))))
        .isEqualTo(new Versionsentscheidung.Widerspruch(ERSTE));
  }

  @Test
  void gleicheVersionDieNurTeilweiseUebereinstimmtIstWiderspruch() {
    var stand = new Versionsstand(List.of(version(T0, V1, WAHR, "1.0", 7, ERSTE)));

    assertThat(stand.entscheiden(V1, List.of(wert(T0, WAHR, "1.0"), wert(T1, WAHR, "1.0"))))
        .isEqualTo(new Versionsentscheidung.Widerspruch(ERSTE));
  }

  @Test
  void widerspruchGehtVorUnzulaessig() {
    var stand =
        new Versionsstand(
            List.of(
                version(T0, V1, WAHR, "1.0", 1, ERSTE), version(T1, V2, WAHR, "1.0", 2, ZWEITE)));

    assertThat(stand.entscheiden(V2, List.of(wert(T0, VORLAEUFIG, "1.0"), wert(T1, WAHR, "3.0"))))
        .isEqualTo(new Versionsentscheidung.Widerspruch(ZWEITE));
  }

  @Test
  void ganzeLieferungFolgtDemSchwerstenTeil() {
    var neu = new Versionsentscheidung.Neu();
    var dublette = new Versionsentscheidung.Dublette(7, ERSTE);
    var unzulaessig = new Versionsentscheidung.Unzulaessig(ZWEITE, T0);
    var widerspruch = new Versionsentscheidung.Widerspruch(ZWEITE);

    assertThat(Versionsentscheidung.fuerGanzeLieferung(List.of(neu, neu))).isEmpty();
    assertThat(
            Versionsentscheidung.fuerGanzeLieferung(
                List.of(neu, new Versionsentscheidung.Korrektur(List.of(T0)))))
        .isEmpty();
    assertThat(Versionsentscheidung.fuerGanzeLieferung(List.of(dublette, dublette)))
        .contains(dublette);
    assertThat(Versionsentscheidung.fuerGanzeLieferung(List.of(dublette, neu)))
        .contains(new Versionsentscheidung.Widerspruch(ERSTE));
    assertThat(Versionsentscheidung.fuerGanzeLieferung(List.of(neu, unzulaessig)))
        .contains(unzulaessig);
    assertThat(Versionsentscheidung.fuerGanzeLieferung(List.of(unzulaessig, widerspruch)))
        .contains(widerspruch);
    assertThat(Versionsentscheidung.fuerGanzeLieferung(List.of(dublette, unzulaessig)))
        .contains(new Versionsentscheidung.Widerspruch(ERSTE));
  }

  static Wertversion version(
      Instant beginn,
      Instant version,
      Messwertstatus status,
      String wert,
      long lieferung,
      UUID nachricht) {
    return new Wertversion(beginn, version, status, new BigDecimal(wert), lieferung, nachricht);
  }

  static Viertelstundenwert wert(Instant beginn, Messwertstatus status, String wert) {
    return new Viertelstundenwert(beginn, status, new BigDecimal(wert), List.of());
  }
}
