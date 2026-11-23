package de.dmnsoftware.mako.messwerte.internal.domain.wert;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record Viertelstundenwert(
    Instant beginn, Messwertstatus status, BigDecimal wert, List<Zusatzangabe> zusatzangaben) {

  public Viertelstundenwert {
    zusatzangaben = List.copyOf(zusatzangaben);
  }

  public Instant ende() {
    return beginn.plus(Zeitraum.VIERTELSTUNDE);
  }

  public boolean hat(String kategorie) {
    return zusatzangaben.stream().anyMatch(angabe -> angabe.kategorie().equals(kategorie));
  }
}
