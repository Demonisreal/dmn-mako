package de.dmnsoftware.mako.edifact.internal.application;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.syntax.LeseGrenzen;
import java.time.Duration;
import java.util.List;

public interface Mandantenregeln {

  Duration lesezeit();

  int paralleleLesungen();

  LeseGrenzen lesegrenzen();

  List<MarktpartnerId> marktpartner(String mandant);
}
