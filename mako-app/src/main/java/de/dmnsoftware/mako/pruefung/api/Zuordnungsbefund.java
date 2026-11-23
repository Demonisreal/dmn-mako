package de.dmnsoftware.mako.pruefung.api;

public sealed interface Zuordnungsbefund {

  record Zugeordnet() implements Zuordnungsbefund {}

  record NichtZugeordnet(String erc) implements Zuordnungsbefund {}

  record NichtGeprueft(String grund) implements Zuordnungsbefund {}
}
