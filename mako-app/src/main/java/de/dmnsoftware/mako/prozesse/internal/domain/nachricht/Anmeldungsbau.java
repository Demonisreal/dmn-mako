package de.dmnsoftware.mako.prozesse.internal.domain.nachricht;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Kundenart;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Wechselgrund;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

public final class Anmeldungsbau {

  static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");

  private static final Pruefidentifikator ANMELDUNG = new Pruefidentifikator(55001);
  private static final String PRODUKT_BILANZKREIS = "9991000002082";

  private Anmeldungsbau() {}

  public static Utilmd bauen(
      Briefkopf kopf,
      String vorgangsnummer,
      MaloId malo,
      LocalDate zuordnungsbeginn,
      Wechselgrund grund,
      Kundenart kundenart,
      Utilmd.Name kunde,
      Utilmd.Anschrift korrespondenzanschrift,
      String bilanzkreis) {
    var vorgang =
        new Utilmd.Vorgang(
            vorgangsnummer,
            ANMELDUNG,
            Optional.of(zuordnungsbeginn.atStartOfDay(DEUTSCHE_ZEIT).toInstant()),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.of(
                new Utilmd.Transaktionsgrund(
                    switch (grund) {
                      case WECHSEL -> "E03";
                      case EINZUG -> "E01";
                    },
                    Optional.of("ZW4"))),
            List.of(),
            Optional.empty(),
            List.of(malo),
            List.of(),
            Optional.empty(),
            List.of(
                new Utilmd.Sequenz(
                    "Z79",
                    Optional.of("1"),
                    Optional.of(new Utilmd.Produkt(PRODUKT_BILANZKREIS, "Z11")),
                    List.of(
                        new Utilmd.Merkmal(
                            Optional.of("Z66"),
                            Optional.empty(),
                            Optional.empty(),
                            List.of(
                                new Utilmd.Merkmalswert(
                                    "ZV4", Optional.empty(), Optional.of(bilanzkreis)))))),
                new Utilmd.Sequenz(
                    "ZH0",
                    Optional.of("1"),
                    Optional.empty(),
                    List.of(
                        new Utilmd.Merkmal(
                            Optional.of("Z65"), Optional.empty(), Optional.of("Z01"), List.of()))),
                new Utilmd.Sequenz(
                    "Z01",
                    Optional.empty(),
                    Optional.empty(),
                    List.of(
                        new Utilmd.Merkmal(
                            Optional.empty(),
                            Optional.of(
                                switch (kundenart) {
                                  case HAUSHALT -> "Z15";
                                  case KEIN_HAUSHALT -> "Z18";
                                }),
                            Optional.empty(),
                            List.of()))),
                new Utilmd.Sequenz(
                    "Z75",
                    Optional.empty(),
                    Optional.empty(),
                    List.of(
                        new Utilmd.Merkmal(
                            Optional.of("Z61"), Optional.of("ZG0"), Optional.empty(), List.of())))),
            List.of(
                new Utilmd.Beteiligter.Kunde("Z09", kunde, Optional.empty()),
                new Utilmd.Beteiligter.Kunde("Z04", kunde, Optional.of(korrespondenzanschrift))));
    return utilmd(kopf, "E01", vorgang);
  }

  static Utilmd utilmd(Briefkopf kopf, String kategorie, Utilmd.Vorgang vorgang) {
    return new Utilmd(
        new Nachrichtenkopf("1", Nachrichtenkennung.UTILMD),
        kategorie,
        kopf.dokumentnummer(),
        kopf.erstelltUm(),
        kopf.absender(),
        kopf.empfaenger(),
        List.of(vorgang));
  }
}
