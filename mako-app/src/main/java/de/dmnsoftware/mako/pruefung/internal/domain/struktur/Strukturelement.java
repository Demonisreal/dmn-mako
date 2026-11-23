package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

public sealed interface Strukturelement permits Segmentdefinition, Gruppendefinition {

  Migstatus status();

  int maxWdh();

  Segmentdefinition ausloeser();
}
