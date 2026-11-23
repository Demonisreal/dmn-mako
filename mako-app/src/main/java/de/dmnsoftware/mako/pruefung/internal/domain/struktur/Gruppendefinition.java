package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import java.util.List;

public record Gruppendefinition(
    String name, Migstatus status, int maxWdh, List<Strukturelement> inhalt)
    implements Strukturelement {

  public Gruppendefinition {
    inhalt = List.copyOf(inhalt);
    if (inhalt.isEmpty() || !(inhalt.getFirst() instanceof Segmentdefinition)) {
      throw new IllegalArgumentException(name + " beginnt nicht mit einem Segment");
    }
    if (maxWdh < 1) {
      throw new IllegalArgumentException("MaxWdh von " + name + " ist kleiner als 1");
    }
  }

  @Override
  public Segmentdefinition ausloeser() {
    return (Segmentdefinition) inhalt.getFirst();
  }
}
