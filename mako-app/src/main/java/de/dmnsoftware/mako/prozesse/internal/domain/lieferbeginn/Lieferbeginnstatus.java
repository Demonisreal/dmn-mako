package de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn;

public enum Lieferbeginnstatus {
  ANGELEGT,
  GESENDET,
  ANERKANNT,
  ZUGEORDNET,
  ABGELEHNT,
  ABGEWIESEN;

  public boolean abgeschlossen() {
    return switch (this) {
      case ANGELEGT, GESENDET, ANERKANNT -> false;
      case ZUGEORDNET, ABGELEHNT, ABGEWIESEN -> true;
    };
  }
}
