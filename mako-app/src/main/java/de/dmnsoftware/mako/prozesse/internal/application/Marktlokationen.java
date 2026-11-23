package de.dmnsoftware.mako.prozesse.internal.application;

import java.util.Optional;

public interface Marktlokationen {

  Optional<Marktlokation> zurMalo(String malo);

  Marktlokation anlegen(String malo, String netzbetreiber);
}
