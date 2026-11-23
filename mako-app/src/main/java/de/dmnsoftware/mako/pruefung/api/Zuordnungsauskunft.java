package de.dmnsoftware.mako.pruefung.api;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import java.time.LocalDate;
import java.util.Optional;

public interface Zuordnungsauskunft {

  Zuordnungsbefund pruefe(
      String mandant,
      Pruefidentifikator pid,
      MarktpartnerId absender,
      Optional<String> bezugsvorgang,
      Optional<MaloId> malo,
      LocalDate stichtag);
}
