package de.dmnsoftware.mako.messwerte.internal.application;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Set;

public interface Partitionen {

  int anlegen(LocalDate von, LocalDate bis);

  Set<YearMonth> vorhanden();
}
