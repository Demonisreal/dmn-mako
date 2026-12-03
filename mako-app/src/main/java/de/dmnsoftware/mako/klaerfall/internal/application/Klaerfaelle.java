package de.dmnsoftware.mako.klaerfall.internal.application;

import de.dmnsoftware.mako.klaerfall.internal.domain.Bezugsart;
import de.dmnsoftware.mako.klaerfall.internal.domain.Klaerfall;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface Klaerfaelle {

  boolean anlegen(Klaerfall klaerfall);

  List<UUID> offeneZu(String mandant, Bezugsart art, UUID bezug);

  void hinweisAnhaengen(
      String mandant, UUID klaerfall, String begruendung, UUID quelleEreignis, Instant zeitpunkt);
}
