package de.dmnsoftware.edifact.kennung;

public sealed interface Meldepunkt permits MaloId, MeloId {

  String id();

  static Meldepunkt aus(String id) {
    return id.startsWith("DE") ? new MeloId(id) : new MaloId(id);
  }
}
