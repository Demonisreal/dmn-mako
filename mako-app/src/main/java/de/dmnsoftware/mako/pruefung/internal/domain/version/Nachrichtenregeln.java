package de.dmnsoftware.mako.pruefung.internal.domain.version;

import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Bedingung;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.BedingungsId;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Bedingungskatalog;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Zeitintervall;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Zeitreihenregel;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Pruefschablone;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Migstruktur;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentdefinition;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public record Nachrichtenregeln(
    Migstruktur struktur,
    Optional<Segmentdefinition> unb,
    Bedingungskatalog katalog,
    Map<BedingungsId, Bedingung> bedingungen,
    Map<Pruefidentifikator, Pruefschablone> schablonen,
    List<Zeitintervall> zeitintervalle,
    List<Zeitreihenregel> zeitreihen) {

  public Nachrichtenregeln {
    bedingungen = Map.copyOf(bedingungen);
    schablonen = Map.copyOf(schablonen);
    zeitintervalle = List.copyOf(zeitintervalle);
    zeitreihen = List.copyOf(zeitreihen);
  }

  public Optional<Pruefschablone> schablone(Pruefidentifikator pid) {
    return Optional.ofNullable(schablonen.get(pid));
  }
}
