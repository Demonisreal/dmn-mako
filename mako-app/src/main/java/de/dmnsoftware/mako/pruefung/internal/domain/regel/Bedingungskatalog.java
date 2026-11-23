package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import java.util.Map;

public record Bedingungskatalog(
    Map<BedingungsId, Wirkung> wirkungen,
    Map<Integer, Bedingungsausdruck> zeitbausteine,
    Map<Integer, Bedingungsausdruck> paketvoraussetzungen) {

  public Bedingungskatalog {
    wirkungen = Map.copyOf(wirkungen);
    zeitbausteine = Map.copyOf(zeitbausteine);
    paketvoraussetzungen = Map.copyOf(paketvoraussetzungen);
  }

  public Wirkung wirkung(BedingungsId id) {
    var wirkung = wirkungen.get(id);
    if (wirkung == null) {
      throw new Ausdrucksfehler("Bedingung " + id.alsText() + " unbekannt");
    }
    return wirkung;
  }

  public Bedingungsausdruck zeitbaustein(Zeitbaustein baustein) {
    var ausdruck = zeitbausteine.get(baustein.nummer());
    if (ausdruck == null) {
      throw new Ausdrucksfehler("Zeitbaustein " + baustein.alsText() + " unbekannt");
    }
    return ausdruck;
  }

  public Bedingungsausdruck paketvoraussetzung(Paketmerkmal merkmal) {
    var ausdruck = paketvoraussetzungen.get(merkmal.paket());
    if (ausdruck == null) {
      throw new Ausdrucksfehler("Paket [" + merkmal.paket() + "P] unbekannt");
    }
    return ausdruck;
  }
}
