package de.dmnsoftware.mako.transport.internal.application;

import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class DateienAbholen {

  private static final Logger log = LoggerFactory.getLogger(DateienAbholen.class);

  private final Kanalregeln regeln;
  private final Annahmeregeln annahmeregeln;
  private final Austausch austausch;
  private final DateiAnnehmen annehmen;
  private int startkanal;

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
    var hoechstgroesse = annahmeregeln.hoechstgroesse();
    int anzahl = 0;
    long gelesen = 0;
    var kanaele = regeln.kanaele();
    var start = startkanal++;
    for (int i = 0; i < kanaele.size(); i++) {
      var eingangskanal = kanaele.get(Math.floorMod(start + i, kanaele.size()));
      var kanal = eingangskanal.kanal();
      try {
        for (var abholung : austausch.anstehend(kanal, regeln.abholung())) {
          if (abholung.groesse() > hoechstgroesse) {
            annehmen.abweisen(
                eingangskanal.mandant(), kanal, abholung.quelle(), abholung.groesse());
            austausch.abgewiesen(kanal, abholung);
            anzahl++;
            continue;
          }
          if (gelesen > 0 && gelesen + abholung.groesse() > regeln.budget()) {
            break;
          }
          var inhalt = austausch.lesen(kanal, abholung, hoechstgroesse);
          if (inhalt.isEmpty()) {
            continue;
          }
          gelesen += inhalt.get().length;
          if (inhalt.get().length > hoechstgroesse) {
            annehmen.abweisen(
                eingangskanal.mandant(), kanal, abholung.quelle(), inhalt.get().length);
            austausch.abgewiesen(kanal, abholung);
          } else {
            annehmen.annehmen(
                eingangskanal.mandant(), inhalt.get(), abholung.quelle(), Optional.of(kanal));
            austausch.erledigt(kanal, abholung);
          }
          anzahl++;
        }
      } catch (RuntimeException e) {
        log.error("Kanal {} nicht abgeholt", kanal.name(), e);
      }
    }
    return anzahl;
  }
}
