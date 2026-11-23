package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Gruppeninstanz;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentvorkommen;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

public record Zeitintervall(
    Wertpfad beginn, Wertpfad ende, Set<Pruefidentifikator> pids, String fundstelle) {

  public record Verletzung(Segmentvorkommen beginn, Segmentvorkommen ende) {}

  public Zeitintervall {
    pids = Set.copyOf(pids);
    if (!beginn.segment().gruppe().equals(ende.segment().gruppe())) {
      throw new IllegalArgumentException("Beginn und Ende liegen in verschiedenen Gruppen");
    }
  }

  public Stream<Verletzung> verletzt(Gruppeninstanz vorfall) {
    var gruppe = beginn.segment().gruppe();
    return vorfall
        .mitNachfahren()
        .filter(instanz -> gruppe.map(instanz.name()::equals).orElse(instanz == vorfall))
        .flatMap(instanz -> {
          var anfang = erstes(beginn, instanz);
          var schluss = erstes(ende, instanz);
          if (anfang.isEmpty() || schluss.isEmpty()) {
            return Stream.empty();
          }
          var von = zeitpunkt(beginn, anfang.get());
          var bis = zeitpunkt(ende, schluss.get());
          return von.isPresent() && bis.isPresent() && !bis.get().isAfter(von.get())
              ? Stream.of(new Verletzung(anfang.get(), schluss.get()))
              : Stream.empty();
        });
  }

  private static Optional<Segmentvorkommen> erstes(Wertpfad pfad, Gruppeninstanz instanz) {
    return instanz.segmente().stream()
        .filter(vorkommen -> pfad.segment().ziel().passt(vorkommen.segment()))
        .findFirst();
  }

  private static Optional<Instant> zeitpunkt(Wertpfad pfad, Segmentvorkommen vorkommen) {
    return vorkommen
        .definition()
        .element(pfad.de(), pfad.vorkommen())
        .map(element -> vorkommen.segment().komponente(element.element(), element.komponente()))
        .flatMap(Auswerter::zeitpunkt);
  }
}
