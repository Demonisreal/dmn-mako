package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Gruppeninstanz;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentvorkommen;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

public record Zeitreihenregel(
    Set<Pruefidentifikator> pids,
    Duration raster,
    Wertpfad zeitraumBeginn,
    Wertpfad zeitraumEnde,
    Wertpfad wertBeginn,
    Wertpfad wertEnde,
    String je,
    List<Regel> regeln,
    String fundstelle) {

  public enum Regel {
    LUECKENLOS,
    OHNE_UEBERSCHNEIDUNG,
    IM_RASTER,
    IM_ZEITRAUM
  }

  public record Verletzung(Regel regel, Segmentvorkommen ort, String detail) {}

  private record Periode(Segmentvorkommen menge, Instant beginn, Instant ende) {}

  public Zeitreihenregel {
    pids = Set.copyOf(pids);
    regeln = List.copyOf(regeln);
    if (raster.isNegative() || raster.isZero() || regeln.isEmpty()) {
      throw new IllegalArgumentException("Zeitreihe braucht ein Raster und mindestens eine Regel");
    }
    if (zeitraumBeginn.segment().gruppe().isEmpty() || wertBeginn.segment().gruppe().isEmpty()) {
      throw new IllegalArgumentException("Zeitraum und Werte brauchen eine Segmentgruppe");
    }
    if (!zeitraumBeginn.segment().gruppe().equals(zeitraumEnde.segment().gruppe())
        || !wertBeginn.segment().gruppe().equals(wertEnde.segment().gruppe())) {
      throw new IllegalArgumentException("Beginn und Ende liegen in verschiedenen Gruppen");
    }
  }

  public Stream<Verletzung> verletzt(Gruppeninstanz vorfall) {
    return vorfall
        .mitNachfahren()
        .filter(instanz -> instanz.name().equals(je))
        .flatMap(this::pruefe);
  }

  private Stream<Verletzung> pruefe(Gruppeninstanz reihe) {
    var bereich = reihe.naechste(zeitraumBeginn.segment().gruppe().orElseThrow());
    if (bereich.isEmpty()) {
      return Stream.empty();
    }
    var von = zeitpunkt(zeitraumBeginn, bereich.get());
    var bis = zeitpunkt(zeitraumEnde, bereich.get());
    if (von.isEmpty() || bis.isEmpty() || !bis.get().isAfter(von.get())) {
      return Stream.empty();
    }
    var gruppe = wertBeginn.segment().gruppe().orElseThrow();
    List<Periode> perioden = new ArrayList<>();
    for (var wert :
        reihe.mitNachfahren().filter(instanz -> instanz.name().equals(gruppe)).toList()) {
      var beginn = zeitpunkt(wertBeginn, wert);
      var ende = zeitpunkt(wertEnde, wert);
      if (beginn.isEmpty() || ende.isEmpty()) {
        return Stream.empty();
      }
      if (ende.get().isAfter(beginn.get())) {
        perioden.add(new Periode(wert.ausloeser(), beginn.get(), ende.get()));
      }
    }
    perioden.sort(Comparator.comparing(Periode::beginn));
    return regeln.stream()
        .flatMap(regel ->
            switch (regel) {
              case LUECKENLOS -> luecke(reihe, perioden, von.get(), bis.get()).stream();
              case OHNE_UEBERSCHNEIDUNG -> ueberschneidung(perioden).stream();
              case IM_RASTER -> ausserhalbDesRasters(perioden).stream();
              case IM_ZEITRAUM -> ausserhalbDesZeitraums(perioden, von.get(), bis.get()).stream();
            });
  }

  private Optional<Verletzung> luecke(
      Gruppeninstanz reihe, List<Periode> perioden, Instant von, Instant bis) {
    var abgedeckt = von;
    for (var periode : perioden) {
      if (periode.beginn().isAfter(abgedeckt)) {
        var ende = periode.beginn().isBefore(bis) ? periode.beginn() : bis;
        return Optional.of(lueckeAb(reihe, abgedeckt, ende));
      }
      if (periode.ende().isAfter(abgedeckt)) {
        abgedeckt = periode.ende();
      }
      if (!abgedeckt.isBefore(bis)) {
        return Optional.empty();
      }
    }
    return Optional.of(lueckeAb(reihe, abgedeckt, bis));
  }

  private static Verletzung lueckeAb(Gruppeninstanz reihe, Instant von, Instant bis) {
    return new Verletzung(Regel.LUECKENLOS, reihe.ausloeser(), "Lücke " + von + " bis " + bis);
  }

  private static Optional<Verletzung> ueberschneidung(List<Periode> perioden) {
    for (int i = 1; i < perioden.size(); i++) {
      var vorige = perioden.get(i - 1);
      var periode = perioden.get(i);
      if (periode.beginn().isBefore(vorige.ende())) {
        return Optional.of(
            new Verletzung(
                Regel.OHNE_UEBERSCHNEIDUNG,
                periode.menge(),
                "überschneidet " + vorige.beginn() + " bis " + vorige.ende()));
      }
    }
    return Optional.empty();
  }

  private Optional<Verletzung> ausserhalbDesRasters(List<Periode> perioden) {
    return perioden.stream()
        .filter(periode ->
            !Duration.between(periode.beginn(), periode.ende()).equals(raster)
                || periode.beginn().getEpochSecond() % raster.toSeconds() != 0)
        .findFirst()
        .map(periode -> new Verletzung(Regel.IM_RASTER, periode.menge(), text(periode)));
  }

  private static Optional<Verletzung> ausserhalbDesZeitraums(
      List<Periode> perioden, Instant von, Instant bis) {
    return perioden.stream()
        .filter(periode -> periode.beginn().isBefore(von) || periode.ende().isAfter(bis))
        .findFirst()
        .map(periode -> new Verletzung(Regel.IM_ZEITRAUM, periode.menge(), text(periode)));
  }

  private static String text(Periode periode) {
    return periode.beginn() + " bis " + periode.ende();
  }

  private static Optional<Instant> zeitpunkt(Wertpfad pfad, Gruppeninstanz instanz) {
    return instanz.segmente().stream()
        .filter(vorkommen -> pfad.segment().ziel().passt(vorkommen.segment()))
        .findFirst()
        .flatMap(vorkommen ->
            vorkommen
                .definition()
                .element(pfad.de(), pfad.vorkommen())
                .map(element ->
                    vorkommen.segment().komponente(element.element(), element.komponente())))
        .flatMap(Auswerter::zeitpunkt);
  }
}
