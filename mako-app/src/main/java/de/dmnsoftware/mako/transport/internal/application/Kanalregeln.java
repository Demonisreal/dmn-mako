package de.dmnsoftware.mako.transport.internal.application;

import java.util.List;
import java.util.Optional;

public interface Kanalregeln {

  List<Eingangskanal> kanaele();

  int abholung();

  long budget();

  default Optional<Eingangskanal> fuerEmpfaenger(String mandant, String empfaenger) {
    return kanaele().stream()
        .filter(kanal -> kanal.mandant().equals(mandant))
        .filter(kanal -> kanal.kanal().absender().contains(empfaenger))
        .findFirst();
  }
}
