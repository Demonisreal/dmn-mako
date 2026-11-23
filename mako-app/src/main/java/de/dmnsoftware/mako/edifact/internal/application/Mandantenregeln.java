package de.dmnsoftware.mako.edifact.internal.application;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import java.time.Duration;
import java.util.List;

public interface Mandantenregeln {

  Duration lesezeit();

  List<MarktpartnerId> marktpartner(String mandant);
}
