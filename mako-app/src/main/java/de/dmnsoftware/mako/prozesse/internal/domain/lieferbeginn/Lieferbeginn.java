package de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn;

import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart.ANTWORT_NB;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart.APERAK;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart.VERSAND;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.ANMELDUNG_ABGELEHNT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.ANMELDUNG_ABGEWIESEN;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.ANTWORT_NACH_FRIST;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.ANTWORT_NB_FEHLT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.APERAK_FEHLT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.KALENDERJAHR_FEHLT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.VERSAND_HAENGT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.ZUORDNUNGSBEGINN_ABWEICHEND;
import static de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnstatus.ABGELEHNT;
import static de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnstatus.ABGEWIESEN;
import static de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnstatus.ANERKANNT;
import static de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnstatus.ANGELEGT;
import static de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnstatus.GESENDET;
import static de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnstatus.ZUGEORDNET;

import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristenrechner;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis.KalenderLuecke;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.Abgelehnt;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.Abgewiesen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.Anerkannt;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.AntwortfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.AperakfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.Bestaetigt;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.ExistierendeZuordnung;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.VersandfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis.Versendet;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.AnmeldungSenden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.BelieferungAnlegen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.FristSetzen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.KlaerungMelden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.VorgangAbschliessen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Eroeffnung;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Fristablauf;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Fristen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Uebergang;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Uebergang.Selbst;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Uebergang.Verboten;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Uebergang.Weiter;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Vorgangsschritt;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Lieferbeginn {

  private Lieferbeginnstatus status;

  private int schrittnummer;

  private final Fristen fristen;

  private final LocalDate zuordnungsbeginn;

  public Lieferbeginn(
      Lieferbeginnstatus status,
      int schrittnummer,
      Map<Fristart, Friststand> fristen,
      LocalDate zuordnungsbeginn) {
    this.status = status;
    this.schrittnummer = schrittnummer;
    this.fristen = new Fristen(fristen);
    this.zuordnungsbeginn = zuordnungsbeginn;
  }

  public static Eroeffnung<Lieferbeginn> anlegen(
      LocalDate zuordnungsbeginn, Instant angelegtUm, Fristenrechner rechner) {
    var vorgang = new Lieferbeginn(ANGELEGT, 0, Map.of(), zuordnungsbeginn);
    List<Aktion> aktionen =
        List.of(new AnmeldungSenden(), new FristSetzen(VERSAND, rechner.versand(angelegtUm)));
    vorgang.fristen.uebernehmen(aktionen);
    return new Eroeffnung<>(vorgang, aktionen);
  }

  public Vorgangsschritt<Lieferbeginnstatus, Lieferbeginnereignis> anwenden(
      Lieferbeginnereignis ereignis, Fristenrechner rechner) {
    var veraltet = ereignis instanceof Fristablauf ablauf && !fristen.ablaufen(ablauf.frist());
    var uebergang =
        veraltet ? new Selbst<Lieferbeginnstatus>(List.of()) : uebergang(ereignis, rechner);
    var schritt = new Vorgangsschritt<>(++schrittnummer, ereignis, status, uebergang);
    fristen.uebernehmen(uebergang.aktionen());
    status = schritt.nach();
    return schritt;
  }

  public Lieferbeginnstatus status() {
    return status;
  }

  public int schrittnummer() {
    return schrittnummer;
  }

  public Map<Fristart, Friststand> fristen() {
    return fristen.stand();
  }

  public LocalDate zuordnungsbeginn() {
    return zuordnungsbeginn;
  }

  private Uebergang<Lieferbeginnstatus> uebergang(
      Lieferbeginnereignis ereignis, Fristenrechner rechner) {
    return switch (ereignis) {
      case Versendet versendet -> versendet(versendet.uebertragungszeitpunkt(), rechner);
      case Anerkannt _ ->
          switch (status) {
            case ANGELEGT, GESENDET ->
                new Weiter<>(ANERKANNT, fristen.erledigen(erfuellt(ereignis)));
            case ANERKANNT, ZUGEORDNET, ABGELEHNT, ABGEWIESEN -> new Selbst<>(List.of());
          };
      case ExistierendeZuordnung _ ->
          switch (status) {
            case ANGELEGT, GESENDET ->
                new Weiter<>(ANERKANNT, fristen.erledigen(erfuellt(ereignis)));
            case ANERKANNT, ZUGEORDNET, ABGELEHNT -> new Selbst<>(List.of());
            case ABGEWIESEN -> new Verboten<>();
          };
      case Abgewiesen _ ->
          switch (status) {
            case ANGELEGT, GESENDET ->
                abschliessen(
                    ABGEWIESEN, ereignis, List.of(new KlaerungMelden(ANMELDUNG_ABGEWIESEN)));
            case ABGEWIESEN -> new Selbst<>(List.of());
            case ANERKANNT, ZUGEORDNET, ABGELEHNT -> new Verboten<>();
          };
      case Bestaetigt bestaetigt ->
          switch (status) {
            case ANGELEGT, GESENDET, ANERKANNT ->
                abschliessen(
                    ZUGEORDNET, ereignis, mitVerspaetung(zuordnung(bestaetigt.zuordnungsbeginn())));
            case ZUGEORDNET, ABGELEHNT, ABGEWIESEN -> new Verboten<>();
          };
      case Abgelehnt _ ->
          switch (status) {
            case ANGELEGT, GESENDET, ANERKANNT ->
                abschliessen(
                    ABGELEHNT,
                    ereignis,
                    mitVerspaetung(List.of(new KlaerungMelden(ANMELDUNG_ABGELEHNT))));
            case ZUGEORDNET, ABGELEHNT, ABGEWIESEN -> new Verboten<>();
          };
      case VersandfristAbgelaufen _ -> new Selbst<>(List.of(new KlaerungMelden(VERSAND_HAENGT)));
      case AperakfristAbgelaufen _ -> new Selbst<>(List.of(new KlaerungMelden(APERAK_FEHLT)));
      case AntwortfristAbgelaufen _ -> new Selbst<>(List.of(new KlaerungMelden(ANTWORT_NB_FEHLT)));
    };
  }

  private Uebergang<Lieferbeginnstatus> versendet(
      Instant uebertragungszeitpunkt, Fristenrechner rechner) {
    if (status.abgeschlossen()) {
      return new Selbst<>(List.of());
    }
    var aktionen = new ArrayList<>(fristen.erledigen(Set.of(VERSAND)));
    if (status == ANGELEGT) {
      aktionen.add(new FristSetzen(APERAK, rechner.aperak(uebertragungszeitpunkt)));
    }
    if (!fristen.gesetzt(ANTWORT_NB)) {
      var antwortfrist = rechner.antwortNetzbetreiber(uebertragungszeitpunkt);
      aktionen.add(new FristSetzen(ANTWORT_NB, antwortfrist));
      if (antwortfrist instanceof KalenderLuecke) {
        aktionen.add(new KlaerungMelden(KALENDERJAHR_FEHLT));
      }
    }
    return status == ANGELEGT ? new Weiter<>(GESENDET, aktionen) : new Selbst<>(aktionen);
  }

  private Uebergang<Lieferbeginnstatus> abschliessen(
      Lieferbeginnstatus ziel, Lieferbeginnereignis ereignis, List<Aktion> folgen) {
    var aktionen = new ArrayList<>(fristen.abschliessen(erfuellt(ereignis)));
    aktionen.addAll(folgen);
    aktionen.add(new VorgangAbschliessen());
    return new Weiter<>(ziel, aktionen);
  }

  private List<Aktion> zuordnung(LocalDate bestaetigterBeginn) {
    return bestaetigterBeginn.equals(zuordnungsbeginn)
        ? List.of(new BelieferungAnlegen(bestaetigterBeginn))
        : List.of(
            new BelieferungAnlegen(bestaetigterBeginn),
            new KlaerungMelden(ZUORDNUNGSBEGINN_ABWEICHEND));
  }

  private List<Aktion> mitVerspaetung(List<Aktion> folgen) {
    if (!fristen.abgelaufen(ANTWORT_NB)) {
      return folgen;
    }
    var verspaetet = new ArrayList<>(folgen);
    verspaetet.add(new KlaerungMelden(ANTWORT_NACH_FRIST));
    return verspaetet;
  }

  private static Set<Fristart> erfuellt(Lieferbeginnereignis ereignis) {
    return switch (ereignis) {
      case Anerkannt _, ExistierendeZuordnung _ -> Set.of(APERAK);
      case Abgewiesen _ -> Set.of(VERSAND, APERAK);
      case Bestaetigt _, Abgelehnt _ -> Set.of(VERSAND, APERAK, ANTWORT_NB);
      case Versendet _,
          VersandfristAbgelaufen _,
          AperakfristAbgelaufen _,
          AntwortfristAbgelaufen _ ->
          Set.of();
    };
  }
}
