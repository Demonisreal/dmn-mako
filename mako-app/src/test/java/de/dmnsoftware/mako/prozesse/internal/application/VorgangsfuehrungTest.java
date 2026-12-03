package de.dmnsoftware.mako.prozesse.internal.application;

import static de.dmnsoftware.mako.prozesse.Prozessumgebung.MANDANT;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.NETZ;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.anmeldung;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.neueMalo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.mako.edifact.api.UtilmdZumVersand;
import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.api.Klaerungsgrund;
import de.dmnsoftware.mako.prozesse.api.VorgangInKlaerung;
import de.dmnsoftware.mako.prozesse.api.VorgangWiedereroeffnet;
import de.dmnsoftware.mako.prozesse.api.Vorgangsart;
import de.dmnsoftware.mako.prozesse.internal.domain.belieferung.Messtechnik;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsanfrage;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferende;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendestatus;
import de.dmnsoftware.mako.pruefung.api.Ausgangsbefund;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class VorgangsfuehrungTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T09:00:00Z");
  private static final LocalDate BEGINN = LocalDate.of(2026, 12, 1);

  private final Prozessfakes fakes = new Prozessfakes(JETZT);

  @Test
  void beendigungNachGehaltenemWiderspruchEroeffnetDenVorgangWieder() {
    var prozess = lieferende(Optional.of(LocalDate.of(2027, 6, 30)));
    anwenden(prozess, new Lieferendeereignis.AntwortVersendet(JETZT));
    anwenden(prozess, new Lieferendeereignis.BeendigungsfristAbgelaufen());
    assertThat(prozess.automat().status()).isEqualTo(Lieferendestatus.BELIEFERUNG_BLEIBT);

    anwenden(prozess, new Lieferendeereignis.BeendigungEingegangen(BEGINN));

    assertThat(prozess.automat().status()).isEqualTo(Lieferendestatus.ENDE_ANGEKUENDIGT);
    assertThat(fakes.alle(VorgangWiedereroeffnet.class))
        .singleElement()
        .satisfies(eroeffnet -> {
          assertThat(eroeffnet.vorgang()).isEqualTo(prozess.kopf().id());
          assertThat(eroeffnet.art()).isEqualTo(Vorgangsart.LIEFERENDE);
          assertThat(eroeffnet.malo()).isEqualTo(prozess.kopf().marktlokation().malo());
        });
    assertThat(fakes.alle(VorgangInKlaerung.class))
        .filteredOn(klaerung -> klaerung.grund() == Klaerungsgrund.WIDERSPRUCH_UEBERGANGEN)
        .singleElement()
        .satisfies(klaerung ->
            assertThat(klaerung.wiedereroeffnung())
                .contains(fakes.alle(VorgangWiedereroeffnet.class).getFirst()));
  }

  @Test
  void schrittnummerZaehltJeAngewendetesEreignis() {
    var ende = lieferende(Optional.empty());
    var beginn =
        fakes
            .vorgaenge
            .laden(
                Mandantenkontext.mit(
                    MANDANT,
                    () -> fakes.lieferbeginnAnlegen().anlegen(anmeldung(neueMalo(), BEGINN))))
            .orElseThrow();

    anwenden(ende, new Lieferendeereignis.AntwortVersendet(JETZT));
    anwenden(ende, new Lieferendeereignis.Anerkannt());
    anwenden(beginn, new Lieferbeginnereignis.Versendet(JETZT));

    assertThat(ende.schrittnummer()).isEqualTo(2);
    assertThat(beginn.schrittnummer()).isEqualTo(1);
  }

  @ParameterizedTest
  @CsvSource({"99, BDEW", "98, DVGW", "40, GS1"})
  void anmeldungGehtAnDieVergabestelleDesNetzbetreibers(String praefix, Vergabestelle stelle) {
    var netzbetreiber = MarktpartnerId.mitPruefziffer(praefix + "0000000002", stelle);
    var anmeldung = anmeldung(neueMalo(), BEGINN);

    Mandantenkontext.mit(
        MANDANT,
        () ->
            fakes
                .lieferbeginnAnlegen()
                .anlegen(
                    new Anmeldung(
                        anmeldung.malo(),
                        netzbetreiber.id(),
                        anmeldung.zuordnungsbeginn(),
                        anmeldung.grund(),
                        anmeldung.kundenart(),
                        anmeldung.kundennummer(),
                        anmeldung.kunde(),
                        anmeldung.korrespondenzanschrift(),
                        anmeldung.vertragsbindungBis(),
                        anmeldung.bilanzkreis())));

    assertThat(fakes.alle(UtilmdZumVersand.class))
        .singleElement()
        .satisfies(auftrag -> assertThat(auftrag.utilmd().empfaenger()).isEqualTo(netzbetreiber));
  }

  @Test
  void fehlerhafteAusgangsnachrichtNenntRegelstandUndVerstoesse() {
    var versand =
        new Nachrichtenversand(
            (mandant, utilmd) ->
                new Ausgangsbefund.Fehlerhaft(
                    "2026-10-01",
                    List.of(
                        new Ausgangsbefund.Ausgangsverstoss(
                            Ausgangsbefund.Art.AHB, "Z29", "[1]", List.of("SG4", "DTM+92")))),
            fakes.vorgaenge,
            fakes.ereignisse::add);
    var anlegen =
        new LieferbeginnAnlegen(
            fakes.vorgaenge,
            fakes.marktlokationen,
            versand,
            fakes.fuehrung(),
            fakes.rechner,
            fakes.ereignisse::add,
            fakes.uhr);

    assertThatIllegalStateException()
        .isThrownBy(() ->
            Mandantenkontext.mit(MANDANT, () -> anlegen.anlegen(anmeldung(neueMalo(), BEGINN))))
        .withMessage("55001 verstößt gegen 2026-10-01: Z29 [SG4, DTM+92]");
    assertThat(fakes.alle(UtilmdZumVersand.class)).isEmpty();
  }

  private Prozess.Ende lieferende(Optional<LocalDate> vertragsbindung) {
    var marktlokation = fakes.marktlokationen.anlegen(neueMalo().id(), NETZ.id());
    var anfrage =
        new Beendigungsanfrage(
            JETZT, LocalDate.of(2026, 11, 23), BEGINN, vertragsbindung, Messtechnik.IMS);
    return new Prozess.Ende(
        new Vorgangskopf(
            UUID.randomUUID(),
            MANDANT,
            Vorgangsart.LIEFERENDE,
            marktlokation,
            NETZ.id(),
            "V1",
            JETZT,
            Optional.of("K1"),
            vertragsbindung),
        Lieferende.eroeffnen(anfrage, fakes.rechner).vorgang());
  }

  private void anwenden(Prozess prozess, Object ereignis) {
    fakes.fuehrung().anwenden(prozess, ereignis, Optional.empty(), Optional.empty(), JETZT);
  }
}
