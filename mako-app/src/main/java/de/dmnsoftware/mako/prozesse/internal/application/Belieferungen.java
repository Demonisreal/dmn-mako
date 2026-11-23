package de.dmnsoftware.mako.prozesse.internal.application;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface Belieferungen {

  Optional<Belieferung> am(UUID marktlokation, LocalDate tag);

  boolean ueberschneidet(UUID marktlokation, LocalDate beginn);

  void anlegen(
      UUID marktlokation,
      String kundennummer,
      LocalDate beginn,
      Optional<LocalDate> vertragsbindungBis);

  void beenden(UUID marktlokation, LocalDate ende);
}
