package de.dmnsoftware.mako.transport.internal.application;

import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class DateienAbholen {

  private final Kanalregeln regeln;
  private final Annahmeregeln annahmeregeln;
  private final Austausch austausch;
  private final DateiAnnehmen annehmen;

  DateienAbholen(
      Kanalregeln regeln,
      Annahmeregeln annahmeregeln,
      Austausch austausch,
      DateiAnnehmen annehmen) {
    this.regeln = regeln;
    this.annahmeregeln = annahmeregeln;
    this.austausch = austausch;
    this.annehmen = annehmen;
  }

  public int abholen() {
    int anzahl = 0;
    for (var eingangskanal : regeln.kanaele()) {
      var kanal = eingangskanal.kanal();
      for (var abholung :
          austausch.abholen(kanal, regeln.abholung(), annahmeregeln.hoechstgroesse())) {
        if (abholung.inhalt().isPresent()) {
          annehmen.annehmen(
              eingangskanal.mandant(),
              abholung.inhalt().get(),
              abholung.quelle(),
              Optional.of(kanal));
          austausch.erledigt(kanal, abholung);
        } else {
          annehmen.abweisen(eingangskanal.mandant(), kanal, abholung.quelle(), abholung.groesse());
          austausch.abgewiesen(kanal, abholung);
        }
        anzahl++;
      }
    }
    return anzahl;
  }
}
