package de.dmnsoftware.mako.pruefung.internal.domain.regel;

public record Paketmerkmal(int paket, int mindestens, int hoechstens) implements Bezug {

  public static final int UNBEGRENZT = Integer.MAX_VALUE;

  public Paketmerkmal {
    if (paket < 1 || mindestens < 0 || hoechstens < mindestens) {
      throw new IllegalArgumentException("Paketmerkmal ist nicht kPn..m mit n ≤ m");
    }
  }

  public boolean unbegrenzt() {
    return hoechstens == UNBEGRENZT;
  }
}
