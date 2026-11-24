package de.dmnsoftware.mako.prozesse.internal.application;

import java.util.Optional;
import java.util.UUID;

public interface Marktlokationen {

  Optional<Marktlokation> zurMalo(String malo);

  Marktlokation anlegen(String malo, String netzbetreiber);

  void meloMerken(UUID marktlokation, String melo);
}
