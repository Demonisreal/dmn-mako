package de.dmnsoftware.mako.prozesse.internal.application;

import java.util.Optional;
import java.util.UUID;

public interface Fristen {

  Optional<Fristzeile> sperren(UUID frist);

  void erinnert(UUID frist);
}
