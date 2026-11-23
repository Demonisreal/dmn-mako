package de.dmnsoftware.mako.pruefung.internal.adapter.regeln;

public final class Regelfehler extends RuntimeException {

  Regelfehler(String meldung) {
    super(meldung);
  }

  Regelfehler(String meldung, Throwable ursache) {
    super(meldung, ursache);
  }
}
