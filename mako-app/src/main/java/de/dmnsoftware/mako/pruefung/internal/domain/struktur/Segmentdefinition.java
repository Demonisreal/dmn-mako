package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import de.dmnsoftware.edifact.syntax.Segment;
import java.util.List;
import java.util.Optional;

public record Segmentdefinition(
    String nr,
    Segmentmuster kennung,
    Migstatus status,
    int maxWdh,
    List<Elementdefinition> elemente)
    implements Strukturelement {

  public Segmentdefinition {
    if (maxWdh < 1) {
      throw new IllegalArgumentException("MaxWdh von " + nr + " ist kleiner als 1");
    }
    elemente = List.copyOf(elemente);
  }

  public String tag() {
    return kennung.tag();
  }

  public boolean passt(Segment segment) {
    return kennung.passt(segment);
  }

  public Optional<Elementdefinition> element(String de, int vorkommen) {
    return elemente.stream()
        .filter(element -> element.de().equals(de))
        .skip(vorkommen - 1L)
        .findFirst();
  }

  @Override
  public Segmentdefinition ausloeser() {
    return this;
  }
}
