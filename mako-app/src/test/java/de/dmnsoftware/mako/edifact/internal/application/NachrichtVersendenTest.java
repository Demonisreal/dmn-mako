package de.dmnsoftware.mako.edifact.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.syntax.LeseGrenzen;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.edifact.api.ContrlZumVersand;
import de.dmnsoftware.mako.edifact.api.Umschlag;
import de.dmnsoftware.mako.edifact.internal.domain.Interchangestatus;
import de.dmnsoftware.mako.edifact.internal.domain.Nachrichtenausschnitt;
import de.dmnsoftware.mako.transport.api.DateiZumVersand;
import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NachrichtVersendenTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:00Z");

  private final Testkennungen kennungen = new Testkennungen(31);
  private final MarktpartnerId wir = kennungen.codenummer();
  private final MarktpartnerId zweiteKennung = kennungen.codenummer();
  private final MarktpartnerId fremd = kennungen.codenummer();
  private final List<Object> ereignisse = new ArrayList<>();
  private final List<String> ausgangsabsender = new ArrayList<>();

  @Test
  void eigenerVorschlagBleibtAbsender() {
    versenden(List.of(wir, zweiteKennung)).versenden(contrl(zweiteKennung));

    assertThat(unbAbsender()).isEqualTo(zweiteKennung);
    assertThat(ausgangsabsender).containsExactly(zweiteKennung.id());
  }

  @Test
  void fremderVorschlagWirdDurchDieErsteEigeneMpIdErsetzt() {
    versenden(List.of(wir, zweiteKennung)).versenden(contrl(fremd));

    assertThat(unbAbsender()).isEqualTo(wir);
    assertThat(ausgangsabsender).containsExactly(wir.id());
  }

  @Test
  void mandantOhneMpIdIstEinProgrammierfehler() {
    var versenden = versenden(List.of());
    var auftrag = contrl(wir);

    assertThatIllegalStateException().isThrownBy(() -> versenden.versenden(auftrag));
    assertThat(ereignisse).isEmpty();
    assertThat(ausgangsabsender).isEmpty();
  }

  private MarktpartnerId unbAbsender() {
    assertThat(ereignisse).singleElement().isInstanceOf(DateiZumVersand.class);
    var datei = (DateiZumVersand) ereignisse.getFirst();
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(datei.inhalt()))) {
      return leser.kopf().absender();
    }
  }

  private ContrlZumVersand contrl(MarktpartnerId vorgeschlagenerAbsender) {
    var bestaetigung = new Testnachrichten(JETZT).bestaetigung("REF7", fremd, wir);
    return ContrlZumVersand.aus(
        UUID.randomUUID(),
        "demo",
        new Umschlag(vorgeschlagenerAbsender, Contrl.Partnerangabe.aus(fremd)),
        bestaetigung,
        JETZT);
  }

  private NachrichtVersenden versenden(List<MarktpartnerId> eigene) {
    var regeln =
        new Mandantenregeln() {
          @Override
          public Duration lesezeit() {
            return Duration.ofSeconds(30);
          }

          @Override
          public int paralleleLesungen() {
            return 4;
          }

          @Override
          public LeseGrenzen lesegrenzen() {
            return LeseGrenzen.STANDARD;
          }

          @Override
          public List<MarktpartnerId> marktpartner(String mandant) {
            return eigene;
          }
        };
    var interchanges =
        new Interchanges() {
          @Override
          public Anlage gelesenAnlegen(
              UUID id,
              String mandant,
              UUID eingang,
              Interchangekopf kopf,
              byte[] kopfdaten,
              Instant erfasstUm) {
            throw new UnsupportedOperationException();
          }

          @Override
          public boolean ohneKopfAnlegen(
              UUID id, String mandant, UUID eingang, Interchangestatus status, Instant erfasstUm) {
            throw new UnsupportedOperationException();
          }

          @Override
          public void nachrichtAnlegen(
              UUID id, String mandant, UUID interchange, Nachrichtenausschnitt ausschnitt) {
            throw new UnsupportedOperationException();
          }

          @Override
          public String naechsteDatenaustauschreferenz() {
            return "42";
          }

          @Override
          public boolean ausgangAnlegen(
              UUID id,
              String mandant,
              UUID auftrag,
              String absender,
              String empfaenger,
              String referenz,
              Instant erfasstUm) {
            ausgangsabsender.add(absender);
            return true;
          }

          @Override
          public Optional<Ausgehend> alsVersendet(
              String mandant, UUID auftrag, Instant versendetUm) {
            return Optional.empty();
          }

          @Override
          public Optional<UUID> auftragZu(
              String mandant, String absender, String empfaenger, String referenz) {
            return Optional.empty();
          }
        };
    return new NachrichtVersenden(
        interchanges, regeln, ereignisse::add, Clock.fixed(JETZT, ZoneOffset.UTC));
  }
}
