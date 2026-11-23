package de.dmnsoftware.mako.prozesse.internal.domain.nachricht;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsentscheidung;
import java.util.List;
import java.util.Optional;

public final class Beendigungsantwortbau {

  private static final String CODELISTE = "E_0624";

  private Beendigungsantwortbau() {}

  public static Utilmd bauen(
      Briefkopf kopf,
      String vorgangsnummer,
      MaloId malo,
      String partnervorgang,
      String transaktionsgrund,
      Beendigungsentscheidung entscheidung) {
    var vorgang =
        new Utilmd.Vorgang(
            vorgangsnummer,
            new Pruefidentifikator(
                switch (entscheidung) {
                  case Beendigungsentscheidung.Zustimmung _ -> 55011;
                  case Beendigungsentscheidung.Widerspruch _ -> 55012;
                }),
            Optional.empty(),
            switch (entscheidung) {
              case Beendigungsentscheidung.Zustimmung(_, var ende) ->
                  Optional.of(ende.atStartOfDay(Anmeldungsbau.DEUTSCHE_ZEIT).toInstant());
              case Beendigungsentscheidung.Widerspruch _ -> Optional.empty();
            },
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.of(new Utilmd.Transaktionsgrund(transaktionsgrund, Optional.empty())),
            List.of(new Utilmd.Antwortstatus(entscheidung.code(), CODELISTE)),
            Optional.empty(),
            List.of(malo),
            List.of(),
            Optional.of(partnervorgang),
            List.of(),
            List.of());
    return Anmeldungsbau.utilmd(kopf, "E02", vorgang);
  }
}
