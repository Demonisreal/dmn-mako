package de.dmnsoftware.mako.prozesse.internal.adapter.kafka;

import de.dmnsoftware.mako.prozesse.api.VorgangAbgeschlossen;
import de.dmnsoftware.mako.prozesse.api.VorgangGestartet;
import de.dmnsoftware.mako.prozesse.api.Vorgangsart;
import de.dmnsoftware.mako.prozesse.api.Vorgangsergebnis;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

final class Vorgangsbeispiele {

  static final UUID VORGANG = UUID.fromString("0b8e5c2d-6a41-4f3e-8d27-91c4e7a5b302");

  static final VorgangGestartet GESTARTET =
      new VorgangGestartet(
          UUID.fromString("7d3f2a1e-4c5b-4e8a-9f10-2b6c8d4e1a01"),
          "9900000000011",
          VORGANG,
          Vorgangsart.LIEFERBEGINN,
          "51238696781",
          LocalDate.of(2026, 12, 1),
          Instant.parse("2026-11-24T08:15:00Z"));

  static final VorgangAbgeschlossen ABGESCHLOSSEN =
      new VorgangAbgeschlossen(
          UUID.fromString("c2a9e4f7-1b3d-4a6e-8c05-7f2d9b1e6a03"),
          "9900000000011",
          VORGANG,
          Vorgangsart.LIEFERBEGINN,
          "51238696781",
          Vorgangsergebnis.ABGELEHNT,
          Optional.of("A07"),
          Instant.parse("2026-11-25T10:02:00Z"));

  private Vorgangsbeispiele() {}
}
