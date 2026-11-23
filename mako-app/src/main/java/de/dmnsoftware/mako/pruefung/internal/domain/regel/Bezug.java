package de.dmnsoftware.mako.pruefung.internal.domain.regel;

public sealed interface Bezug extends Bedingungsausdruck
    permits BedingungsId, Zeitbaustein, Paketmerkmal {}
