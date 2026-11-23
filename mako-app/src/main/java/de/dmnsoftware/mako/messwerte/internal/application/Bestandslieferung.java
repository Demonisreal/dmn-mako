package de.dmnsoftware.mako.messwerte.internal.application;

import java.util.List;
import java.util.UUID;

public record Bestandslieferung(
    long id,
    UUID nachricht,
    String art,
    String status,
    String inhaltSha256,
    List<Long> zeitreihen) {

  public Bestandslieferung {
    zeitreihen = List.copyOf(zeitreihen);
  }
}
