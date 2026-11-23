package de.dmnsoftware.mako.messwerte.internal.application;

public interface Laufsperre {

  boolean lueckenlauf(String mandant);
}
