package de.dmnsoftware.mako.prozesse.internal.domain.klaerung;

import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Prioritaet.HOCH;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Prioritaet.NORMAL;

public enum Klaerungsgrund {
  VERSAND_HAENGT(HOCH),
  APERAK_FEHLT(NORMAL),
  ANTWORT_NB_FEHLT(NORMAL),
  ANTWORT_NACH_FRIST(NORMAL),
  ANMELDUNG_ABGELEHNT(NORMAL),
  ANMELDUNG_ABGEWIESEN(NORMAL),
  ZUSTIMMUNG_FINGIERT(NORMAL),
  ANTWORT_ABGEWIESEN(NORMAL),
  BEENDIGUNG_FEHLT(NORMAL),
  WIDERSPRUCH_UEBERGANGEN(HOCH),
  ZUORDNUNGSBEGINN_ABWEICHEND(NORMAL),
  ZUORDNUNGSENDE_UNZULAESSIG(HOCH),
  SCHLUSSWERT_FEHLT(NORMAL),
  KALENDERJAHR_FEHLT(HOCH),
  UNERWARTETE_NACHRICHT(NORMAL);

  private final Prioritaet prioritaet;

  Klaerungsgrund(Prioritaet prioritaet) {
    this.prioritaet = prioritaet;
  }

  public Prioritaet prioritaet() {
    return prioritaet;
  }
}
