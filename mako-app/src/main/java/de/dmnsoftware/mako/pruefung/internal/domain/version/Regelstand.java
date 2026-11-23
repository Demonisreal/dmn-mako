package de.dmnsoftware.mako.pruefung.internal.domain.version;

public record Regelstand(String verzeichnis, String sha256) {

  public String alsText() {
    return verzeichnis + "@" + sha256;
  }
}
