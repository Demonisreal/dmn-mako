package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

public enum Migstatus {
  M,
  R,
  D,
  C,
  O,
  N;

  public boolean pflicht() {
    return this == M || this == R;
  }
}
