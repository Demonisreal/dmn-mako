package de.dmnsoftware.mako.klaerfall.internal.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public record Klaerfall(
    UUID id,
    String mandant,
    Ursache ursache,
    Prioritaet prioritaet,
    Bezugsart bezugsart,
    UUID bezug,
    Optional<String> code,
    Instant fristUm,
    UUID quelleEreignis,
    Instant angelegtUm) {}
