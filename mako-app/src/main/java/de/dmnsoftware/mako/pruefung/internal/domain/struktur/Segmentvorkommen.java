package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import de.dmnsoftware.edifact.syntax.GelesenesSegment;
import de.dmnsoftware.edifact.syntax.Segment;

public record Segmentvorkommen(
    Segmentdefinition definition, GelesenesSegment gelesen, int position) {

  public Segment segment() {
    return gelesen.segment();
  }
}
