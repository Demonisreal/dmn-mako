package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Gruppeninstanz;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentbaum;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentdefinition;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentvorkommen;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Strukturelement;
import java.time.Instant;
import java.util.Optional;

public record Pruefstelle(
    Segmentbaum baum,
    Gruppeninstanz instanz,
    Optional<Strukturelement> gegenstand,
    Optional<Segmentvorkommen> segment,
    Optional<String> wert,
    Segment unb,
    Optional<Segmentdefinition> umschlag,
    Instant empfangenUm) {

  public Pruefstelle(Segmentbaum baum, Gruppeninstanz instanz, Segment unb, Instant empfangenUm) {
    this(baum, instanz, unb, Optional.empty(), empfangenUm);
  }

  public Pruefstelle(
      Segmentbaum baum,
      Gruppeninstanz instanz,
      Segment unb,
      Optional<Segmentdefinition> umschlag,
      Instant empfangenUm) {
    this(
        baum,
        instanz,
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        unb,
        umschlag,
        empfangenUm);
  }

  public Pruefstelle fuer(Strukturelement zeile) {
    return new Pruefstelle(
        baum, instanz, Optional.of(zeile), segment, wert, unb, umschlag, empfangenUm);
  }

  public Pruefstelle im(Segmentvorkommen vorkommen) {
    return new Pruefstelle(
        baum,
        instanz,
        Optional.of(vorkommen.definition()),
        Optional.of(vorkommen),
        wert,
        unb,
        umschlag,
        empfangenUm);
  }

  public Pruefstelle mitWert(String eigenerWert) {
    return new Pruefstelle(
        baum, instanz, gegenstand, segment, Optional.of(eigenerWert), unb, umschlag, empfangenUm);
  }
}
