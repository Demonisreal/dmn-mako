package de.dmnsoftware.mako.prozesse.internal.domain.vorgang;

import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis;
import de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund;
import de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Prioritaet;
import java.time.LocalDate;

public sealed interface Aktion {

  record AnmeldungSenden() implements Aktion {}

  record BeendigungsantwortSenden() implements Aktion {}

  record FristSetzen(Fristart art, Fristergebnis termin) implements Aktion {}

  record FristErledigen(Fristart art) implements Aktion {}

  record FristAufheben(Fristart art) implements Aktion {}

  record BelieferungAnlegen(LocalDate zuordnungsbeginn) implements Aktion {}

  record BelieferungBeenden(LocalDate zuordnungsende) implements Aktion {}

  record KlaerungMelden(Klaerungsgrund grund, Prioritaet prioritaet) implements Aktion {

    public KlaerungMelden(Klaerungsgrund grund) {
      this(grund, grund.prioritaet());
    }
  }

  record VorgangAbschliessen() implements Aktion {}

  record VorgangWiedereroeffnen() implements Aktion {}
}
