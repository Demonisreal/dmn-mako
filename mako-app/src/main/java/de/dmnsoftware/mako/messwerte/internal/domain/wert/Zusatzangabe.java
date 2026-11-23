package de.dmnsoftware.mako.messwerte.internal.domain.wert;

import java.time.Instant;

public record Zusatzangabe(Instant beginn, String kategorie, String code) {

  public static final String ERSATZWERTBILDUNGSVERFAHREN = "Z32";
  public static final String PLAUSIBILISIERUNGSHINWEIS = "Z33";
  public static final String KORREKTURGRUND = "Z34";
  public static final String GRUND_DER_ERSATZWERTBILDUNG = "Z40";
  public static final String MESSKLASSIFIZIERUNG = "10";
}
