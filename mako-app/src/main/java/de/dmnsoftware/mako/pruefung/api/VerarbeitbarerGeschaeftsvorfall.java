package de.dmnsoftware.mako.pruefung.api;

import java.util.Optional;

public record VerarbeitbarerGeschaeftsvorfall(
    int position, Optional<String> vorgangsnummer, String pruefidentifikator) {}
