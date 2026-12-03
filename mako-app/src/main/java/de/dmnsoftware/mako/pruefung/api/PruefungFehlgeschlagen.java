package de.dmnsoftware.mako.pruefung.api;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public sealed interface PruefungFehlgeschlagen {

  UUID pruefergebnis();

  UUID interchange();

  String mandant();

  record UebertragungsdateiAbgelehnt(
      UUID pruefergebnis, UUID interchange, String mandant, UUID auftrag)
      implements PruefungFehlgeschlagen {}

  record UebertragungsdateiZurKlaerung(
      UUID pruefergebnis,
      UUID interchange,
      String mandant,
      Klaerungsgrund grund,
      Instant faelligBis)
      implements PruefungFehlgeschlagen {}

  record NachrichtAbgelehnt(
      UUID pruefergebnis,
      UUID interchange,
      String mandant,
      UUID nachricht,
      UUID auftrag,
      List<String> fehlercodes)
      implements PruefungFehlgeschlagen {

    public NachrichtAbgelehnt {
      fehlercodes = List.copyOf(fehlercodes);
    }
  }

  record GeschaeftsvorfallAbgelehnt(
      UUID pruefergebnis,
      UUID interchange,
      String mandant,
      UUID nachricht,
      int position,
      Optional<String> vorgangsnummer,
      UUID auftrag,
      List<String> fehlercodes,
      Optional<Klaerungsgrund> grund)
      implements PruefungFehlgeschlagen {

    public GeschaeftsvorfallAbgelehnt {
      fehlercodes = List.copyOf(fehlercodes);
    }
  }

  record GeschaeftsvorfallZurKlaerung(
      UUID pruefergebnis,
      UUID interchange,
      String mandant,
      UUID nachricht,
      int position,
      Optional<String> vorgangsnummer,
      Klaerungsgrund grund,
      Instant faelligBis)
      implements PruefungFehlgeschlagen {}
}
