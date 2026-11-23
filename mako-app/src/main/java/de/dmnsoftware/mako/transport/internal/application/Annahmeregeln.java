package de.dmnsoftware.mako.transport.internal.application;

public interface Annahmeregeln {

  boolean mandantBekannt(String mandant);

  long hoechstgroesse();
}
