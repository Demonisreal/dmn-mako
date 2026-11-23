package de.dmnsoftware.mako.messwerte.internal.domain.lieferung;

import de.dmnsoftware.mako.messwerte.internal.domain.wert.Energiemenge;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zaehlerstand;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.util.List;

public sealed interface Lieferung {

  Lieferungskopf kopf();

  record Lastganglieferung(
      Lieferungskopf kopf,
      String meldepunkt,
      Zeitraum uebertragungszeitraum,
      List<Lieferungsteil<Viertelstundenwert>> teile)
      implements Lieferung {

    public Lastganglieferung {
      teile = List.copyOf(teile);
    }
  }

  record Zaehlerstandslieferung(
      Lieferungskopf kopf, String meldepunkt, List<Lieferungsteil<Zaehlerstand>> teile)
      implements Lieferung {

    public Zaehlerstandslieferung {
      teile = List.copyOf(teile);
    }
  }

  record Energiemengenlieferung(
      Lieferungskopf kopf,
      String meldepunkt,
      boolean korrekturenergiemenge,
      List<Lieferungsteil<Energiemenge>> teile)
      implements Lieferung {

    public Energiemengenlieferung {
      teile = List.copyOf(teile);
    }
  }

  record Stornolieferung(Lieferungskopf kopf, String stornierteDokumentennummer)
      implements Lieferung {}
}
