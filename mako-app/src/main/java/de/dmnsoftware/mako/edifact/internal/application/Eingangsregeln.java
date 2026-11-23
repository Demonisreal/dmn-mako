package de.dmnsoftware.mako.edifact.internal.application;

import java.time.Duration;
import java.util.Set;

public interface Eingangsregeln {

  Duration lesezeit();

  Set<String> marktpartnerIds(String mandant);
}
