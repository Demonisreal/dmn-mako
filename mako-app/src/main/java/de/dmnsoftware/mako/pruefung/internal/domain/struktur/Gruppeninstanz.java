package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

public final class Gruppeninstanz {

  private final Gruppendefinition definition;
  private final Gruppeninstanz eltern;
  private final List<Segmentvorkommen> segmente = new ArrayList<>();
  private final List<Gruppeninstanz> gruppen = new ArrayList<>();
  private final Map<Object, List<Segmentvorkommen>> treffer = new HashMap<>();

  Gruppeninstanz(Gruppendefinition definition, Gruppeninstanz eltern) {
    this.definition = definition;
    this.eltern = eltern;
  }

  public Gruppendefinition definition() {
    return definition;
  }

  public String name() {
    return definition.name();
  }

  public Optional<Gruppeninstanz> eltern() {
    return Optional.ofNullable(eltern);
  }

  public List<Segmentvorkommen> segmente() {
    return Collections.unmodifiableList(segmente);
  }

  public List<Gruppeninstanz> gruppen() {
    return Collections.unmodifiableList(gruppen);
  }

  public Segmentvorkommen ausloeser() {
    return segmente.getFirst();
  }

  public Stream<Gruppeninstanz> mitNachfahren() {
    return Stream.concat(Stream.of(this), gruppen.stream().flatMap(Gruppeninstanz::mitNachfahren));
  }

  public Stream<Segmentvorkommen> alleSegmente() {
    return mitNachfahren().flatMap(instanz -> instanz.segmente.stream());
  }

  public List<Segmentvorkommen> treffer(
      Object suche, Function<Gruppeninstanz, List<Segmentvorkommen>> finden) {
    return treffer.computeIfAbsent(suche, _ -> finden.apply(this));
  }

  public Stream<Gruppeninstanz> mitVorfahren() {
    return Stream.iterate(this, instanz -> instanz != null, instanz -> instanz.eltern);
  }

  public Gruppeninstanz wurzel() {
    return mitVorfahren().reduce((kind, vorfahr) -> vorfahr).orElseThrow();
  }

  public Optional<Gruppeninstanz> naechste(String gruppe) {
    return mitVorfahren().filter(instanz -> instanz.name().equals(gruppe)).findFirst();
  }

  public Gruppeninstanz vorgang(Migstruktur struktur) {
    return struktur
        .vorgang()
        .flatMap(nr ->
            mitVorfahren()
                .filter(instanz -> instanz.definition.ausloeser().nr().equals(nr))
                .findFirst())
        .orElseGet(this::wurzel);
  }

  void fuegeHinzu(Segmentvorkommen vorkommen) {
    segmente.add(vorkommen);
  }

  Gruppeninstanz neueGruppe(Gruppendefinition gruppe) {
    var instanz = new Gruppeninstanz(gruppe, this);
    gruppen.add(instanz);
    return instanz;
  }
}
