package de.dmnsoftware.mako.prozesse.internal.domain.lieferende;

public enum Lieferendestatus {
  ANTWORT_OFFEN,
  ZUGESTIMMT,
  WIDERSPROCHEN,
  ZUSTIMMUNG_FINGIERT,
  ENDE_ANGEKUENDIGT,
  BELIEFERUNG_BLEIBT,
  ABGESCHLOSSEN;

  public boolean abgeschlossen() {
    return switch (this) {
      case ANTWORT_OFFEN, ZUGESTIMMT, WIDERSPROCHEN, ZUSTIMMUNG_FINGIERT, ENDE_ANGEKUENDIGT ->
          false;
      case BELIEFERUNG_BLEIBT, ABGESCHLOSSEN -> true;
    };
  }
}
