package de.dmnsoftware.edifact.kennung;

import java.util.regex.Pattern;

public record MeloId(String id) implements Meldepunkt {

  private static final Pattern FORMAT = Pattern.compile("DE[0-9A-Z]{31}");

  public MeloId {
    if (!FORMAT.matcher(id).matches()) {
      throw new IllegalArgumentException("MeLo-ID muss 33 Zeichen haben und mit DE beginnen");
    }
  }
}
