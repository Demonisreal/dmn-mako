package de.dmnsoftware.mako.messwerte.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.messwerte.Testuhr;
import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import de.dmnsoftware.mako.messwerte.api.MesswertlieferungAbgewiesen;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import de.dmnsoftware.mako.pruefung.api.VerarbeitbarerGeschaeftsvorfall;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MsconsAnnehmenTest {

  private static final String MANDANT = "9900000000011";
  private static final VerarbeitbarerGeschaeftsvorfall LASTGANG =
      new VerarbeitbarerGeschaeftsvorfall(1, Optional.empty(), "13025");

  private final Testlager lager = new Testlager();
  private final List<Object> ereignisse = new ArrayList<>();
  private final MsconsAnnehmen annehmen =
      new MsconsAnnehmen(lager, ereignisse::add, new Testuhr(LieferungsverarbeitungTest.JETZT));

  @Test
  void verarbeitbareMsconsWirdZumFaelligenPosten() {
    var geprueft = geprueft("MSCONS", List.of(LASTGANG));

    annehmen.geprueft(geprueft);

    var posten = lager.zeile(geprueft.nachricht());
    assertThat(posten.toString()).isEqualTo("OFFEN 0");
    assertThat(posten.posten.pruefidentifikator()).isEqualTo("13025");
    assertThat(posten.posten.mandant()).isEqualTo(MANDANT);
    assertThat(posten.posten.interchange()).isEqualTo(geprueft.interchange());
    assertThat(posten.posten.faelligUm()).isEqualTo(LieferungsverarbeitungTest.JETZT);
    assertThat(ereignisse).isEmpty();
  }

  @Test
  void andererTypOderOhneVerarbeitbarenVorfallErgibtNichts() {
    annehmen.geprueft(geprueft("UTILMD", List.of(LASTGANG)));
    annehmen.geprueft(geprueft("MSCONS", List.of()));

    assertThat(lager.posten).isEmpty();
  }

  @Test
  void mehrereVorfaelleWerdenEinmalAbgewiesen() {
    var geprueft =
        geprueft(
            "MSCONS",
            List.of(LASTGANG, new VerarbeitbarerGeschaeftsvorfall(2, Optional.empty(), "13018")));

    annehmen.geprueft(geprueft);
    annehmen.geprueft(geprueft);

    assertThat(lager.zeile(geprueft.nachricht()).toString())
        .isEqualTo("ABGEWIESEN 0 MEHRERE_GESCHAEFTSVORFAELLE");
    assertThat(ereignisse)
        .singleElement()
        .isInstanceOfSatisfying(
            MesswertlieferungAbgewiesen.class,
            abgewiesen -> {
              assertThat(abgewiesen.grund()).isEqualTo(Abweisungsgrund.MEHRERE_GESCHAEFTSVORFAELLE);
              assertThat(abgewiesen.nachricht()).isEqualTo(geprueft.nachricht());
              assertThat(abgewiesen.mandant()).isEqualTo(MANDANT);
              assertThat(abgewiesen.bezugsnachricht()).isEmpty();
            });
  }

  private static NachrichtGeprueft geprueft(
      String typ, List<VerarbeitbarerGeschaeftsvorfall> vorfaelle) {
    return new NachrichtGeprueft(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        MANDANT,
        typ,
        LocalDate.of(2026, 10, 1),
        vorfaelle);
  }
}
