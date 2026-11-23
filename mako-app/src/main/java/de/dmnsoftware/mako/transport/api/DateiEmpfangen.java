package de.dmnsoftware.mako.transport.api;

import java.time.Instant;
import java.util.UUID;

public record DateiEmpfangen(
    UUID eingang, String mandant, Instant empfangenUm, long groesse, String sha256) {}
