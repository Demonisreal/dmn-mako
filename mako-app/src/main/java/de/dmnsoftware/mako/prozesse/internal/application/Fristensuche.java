package de.dmnsoftware.mako.prozesse.internal.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface Fristensuche {

  record Treffer(UUID frist, String mandant) {}

  List<Treffer> faellig(Instant jetzt, int hoechstens);

  List<Treffer> zuErinnern(Instant jetzt, int hoechstens);
}
