package de.dmnsoftware.mako.klaerfall.internal.domain;

import static de.dmnsoftware.mako.klaerfall.internal.domain.Prioritaet.HOCH;
import static de.dmnsoftware.mako.klaerfall.internal.domain.Prioritaet.NORMAL;

import java.util.List;
import java.util.Set;

public enum Ursache {
  SYNTAXFEHLER(NORMAL),
  AHB_FEHLER(NORMAL),
  ZUORDNUNG_FEHLGESCHLAGEN(NORMAL),
  DATEI_ZU_GROSS(NORMAL),
  UNB_UNBRAUCHBAR(NORMAL),
  CONTRL_MIT_FEHLER(NORMAL),
  HUELLREGEL_VERLETZT(NORMAL),
  PID_OHNE_SCHABLONE(NORMAL),
  PRUEFZEIT_UEBERSCHRITTEN(NORMAL),
  LESEN_ABGEBROCHEN(NORMAL),
  NACHRICHT_ZU_GROSS(NORMAL),
  ABSENDER_NICHT_IM_KANAL(HOCH),
  ABSENDER_NICHT_NETZBETREIBER(HOCH),
  VORGANGSNUMMER_DOPPELT(HOCH),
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
  UNERWARTETE_NACHRICHT(NORMAL),
  BELIEFERUNG_UEBERLAPPT(HOCH),
  FRIST_NICHT_BEARBEITBAR(HOCH),
  FRIST_LAEUFT_AB(HOCH),
  FRIST_ABGELAUFEN(HOCH),
  MESSWERT_UNPLAUSIBEL(NORMAL),
  MESSWERTLIEFERUNG_ABGEWIESEN(NORMAL),
  MESSWERTE_FEHLEN(NORMAL);

  private static final Set<String> ZUORDNUNGSCODES =
      Set.of(
          "Z10", "Z14", "Z15", "Z16", "Z17", "Z18", "Z24", "Z25", "Z26", "Z33", "Z42", "Z43",
          "Z44");

  private final Prioritaet prioritaet;

  Ursache(Prioritaet prioritaet) {
    this.prioritaet = prioritaet;
  }

  public Prioritaet prioritaet() {
    return prioritaet;
  }

  public static Ursache fuerFehlercodes(List<String> fehlercodes) {
    return fehlercodes.stream().anyMatch(ZUORDNUNGSCODES::contains)
        ? ZUORDNUNG_FEHLGESCHLAGEN
        : AHB_FEHLER;
  }
}
