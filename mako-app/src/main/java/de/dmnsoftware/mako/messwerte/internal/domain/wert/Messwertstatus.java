package de.dmnsoftware.mako.messwerte.internal.domain.wert;

import de.dmnsoftware.edifact.nachricht.Mscons;
import java.util.Arrays;
import java.util.Optional;

public enum Messwertstatus {
  WAHR(1, "220"),
  ERSATZWERT(2, "67"),
  VORLAEUFIG(3, "Z18"),
  LIEFERSCHEIN(4, "Z31");

  private final short code;
  private final String qualifier;

  Messwertstatus(int code, String qualifier) {
    this.code = (short) code;
    this.qualifier = qualifier;
  }

  public short code() {
    return code;
  }

  public static Messwertstatus ausCode(short code) {
    return Arrays.stream(values())
        .filter(status -> status.code == code)
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unbekannter Messwertstatus " + code));
  }

  public static Optional<Messwertstatus> aus(Mscons.Messwertstatus empfangen) {
    return Arrays.stream(values())
        .filter(status -> status.qualifier.equals(empfangen.code()))
        .findFirst();
  }
}
