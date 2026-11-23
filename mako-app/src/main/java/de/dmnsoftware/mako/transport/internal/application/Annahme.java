package de.dmnsoftware.mako.transport.internal.application;

import java.util.UUID;

public sealed interface Annahme {

  record Angenommen(UUID eingang) implements Annahme {}

  record Doppelt() implements Annahme {}

  record ZuGross(long groesse, long hoechstgroesse) implements Annahme {}
}
