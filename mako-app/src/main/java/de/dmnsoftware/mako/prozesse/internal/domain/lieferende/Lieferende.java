package de.dmnsoftware.mako.prozesse.internal.domain.lieferende;

import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart.ANTWORT_LFA;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart.APERAK;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart.BEENDIGUNG;
import static de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart.SCHLUSSWERT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.ANTWORT_ABGEWIESEN;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.APERAK_FEHLT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.BEENDIGUNG_FEHLT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.KALENDERJAHR_FEHLT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.SCHLUSSWERT_FEHLT;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.WIDERSPRUCH_UEBERGANGEN;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.ZUORDNUNGSENDE_UNZULAESSIG;
import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.ZUSTIMMUNG_FINGIERT;
import static de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendestatus.ABGESCHLOSSEN;
import static de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendestatus.ANTWORT_OFFEN;
import static de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendestatus.BELIEFERUNG_BLEIBT;
import static de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendestatus.ENDE_ANGEKUENDIGT;
import static de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendestatus.WIDERSPROCHEN;
import static de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendestatus.ZUGESTIMMT;

import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristenrechner;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis.Faellig;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis.KalenderLuecke;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand;
import de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund;
import de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Prioritaet;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsentscheidung.Widerspruch;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsentscheidung.Zustimmung;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.Anerkannt;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.AntwortAbgewiesen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.AntwortVersendet;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.AntwortfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.AperakfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.BeendigungEingegangen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.BeendigungsfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.SchlusswertEingegangen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis.SchlusswertfristAbgelaufen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.BeendigungsantwortSenden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.BelieferungBeenden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.FristSetzen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.KlaerungMelden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.VorgangAbschliessen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.VorgangWiedereroeffnen;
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
import java.util.Optional;
import java.util.Set;

public final class Lieferende {

  private Lieferendestatus status;

  private int schrittnummer;

  private final Fristen fristen;

  private final Beendigungsanfrage anfrage;

  private final Beendigungsentscheidung entscheidung;

  private LocalDate zuordnungsende;

  private boolean antwortQuittiert;

  public Lieferende(
      Lieferendestatus status,
      int schrittnummer,
      Map<Fristart, Friststand> fristen,
      Beendigungsanfrage anfrage,
      Beendigungsentscheidung entscheidung,
      Optional<LocalDate> zuordnungsende,
      boolean antwortQuittiert) {
    this.status = status;
    this.schrittnummer = schrittnummer;
    this.fristen = new Fristen(fristen);
    this.anfrage = anfrage;
    this.entscheidung = entscheidung;
    this.zuordnungsende = zuordnungsende.orElse(null);
    this.antwortQuittiert = antwortQuittiert;
  }

  public static Eroeffnung<Lieferende> eroeffnen(
      Beendigungsanfrage anfrage, Fristenrechner rechner) {
    var vorgang =
        new Lieferende(
            ANTWORT_OFFEN,
            0,
            Map.of(),
            anfrage,
            Beendigungsentscheidung.treffen(anfrage, rechner),
            Optional.empty(),
            false);
    var antwortfrist = rechner.antwortAltlieferant(anfrage.uebertragungstagAnmeldung());
    var aktionen = new ArrayList<Aktion>();
    aktionen.add(new BeendigungsantwortSenden());
    aktionen.add(new FristSetzen(ANTWORT_LFA, antwortfrist));
    aktionen.add(
        new FristSetzen(BEENDIGUNG, rechner.beendigung(anfrage.uebertragungstagAnmeldung())));
    if (antwortfrist instanceof KalenderLuecke) {
      aktionen.add(new KlaerungMelden(KALENDERJAHR_FEHLT));
    }
    vorgang.fristen.uebernehmen(aktionen);
    return new Eroeffnung<>(vorgang, aktionen);
  }

  public Vorgangsschritt<Lieferendestatus, Lieferendeereignis> anwenden(
      Lieferendeereignis ereignis, Fristenrechner rechner) {
    var veraltet = ereignis instanceof Fristablauf ablauf && !fristen.ablaufen(ablauf.frist());
    var uebergang =
        veraltet ? new Selbst<Lieferendestatus>(List.of()) : uebergang(ereignis, rechner);
    var schritt = new Vorgangsschritt<>(++schrittnummer, ereignis, status, uebergang);
    switch (ereignis) {
      case BeendigungEingegangen beendigung when uebergang instanceof Weiter ->
          zuordnungsende = beendigung.zuordnungsende();
      case Anerkannt _, AntwortAbgewiesen _ -> antwortQuittiert = true;
      default -> {}
    }
    fristen.uebernehmen(uebergang.aktionen());
    status = schritt.nach();
    return schritt;
  }

  public Lieferendestatus status() {
    return status;
  }

  public int schrittnummer() {
    return schrittnummer;
  }

  public Map<Fristart, Friststand> fristen() {
    return fristen.stand();
  }

  public Beendigungsanfrage anfrage() {
    return anfrage;
  }

  public Beendigungsentscheidung entscheidung() {
    return entscheidung;
  }

  public Optional<LocalDate> zuordnungsende() {
    return Optional.ofNullable(zuordnungsende);
  }

  public boolean antwortQuittiert() {
    return antwortQuittiert;
  }

  private Uebergang<Lieferendestatus> uebergang(
      Lieferendeereignis ereignis, Fristenrechner rechner) {
    return switch (ereignis) {
      case AntwortVersendet versendet ->
          status == ANTWORT_OFFEN
              ? antwortVersendet(versendet.uebertragungszeitpunkt(), rechner)
              : new Selbst<>(List.of());
      case Anerkannt _ -> new Selbst<>(fristen.erledigen(Set.of(APERAK)));
      case AntwortAbgewiesen _ ->
          switch (status) {
            case ANTWORT_OFFEN, ZUGESTIMMT, WIDERSPROCHEN ->
                new Selbst<>(
                    mitAntwortklaerung(fristen.erledigen(Set.of(APERAK)), ANTWORT_ABGEWIESEN));
            case ZUSTIMMUNG_FINGIERT, ENDE_ANGEKUENDIGT ->
                new Selbst<>(fristen.erledigen(Set.of(APERAK)));
            case BELIEFERUNG_BLEIBT, ABGESCHLOSSEN -> new Verboten<>();
          };
      case BeendigungEingegangen beendigung ->
          switch (status) {
            case ANTWORT_OFFEN,
                ZUGESTIMMT,
                WIDERSPROCHEN,
                ZUSTIMMUNG_FINGIERT,
                BELIEFERUNG_BLEIBT ->
                endeAngekuendigt(beendigung.zuordnungsende(), rechner);
            case ENDE_ANGEKUENDIGT, ABGESCHLOSSEN ->
                beendigung.zuordnungsende().equals(zuordnungsende)
                    ? new Selbst<>(List.of())
                    : new Verboten<>();
          };
      case SchlusswertEingegangen _ ->
          switch (status) {
            case ENDE_ANGEKUENDIGT -> abschliessen(ABGESCHLOSSEN, Set.of(SCHLUSSWERT));
            case ABGESCHLOSSEN -> new Selbst<>(List.of());
            case ANTWORT_OFFEN,
                ZUGESTIMMT,
                WIDERSPROCHEN,
                ZUSTIMMUNG_FINGIERT,
                BELIEFERUNG_BLEIBT ->
                new Verboten<>();
          };
      case AntwortfristAbgelaufen _ ->
          new Weiter<>(
              Lieferendestatus.ZUSTIMMUNG_FINGIERT,
              mitAntwortklaerung(List.of(), ZUSTIMMUNG_FINGIERT));
      case AperakfristAbgelaufen _ -> new Selbst<>(mitAntwortklaerung(List.of(), APERAK_FEHLT));
      case BeendigungsfristAbgelaufen _ ->
          status == WIDERSPROCHEN
              ? abschliessen(BELIEFERUNG_BLEIBT, Set.of())
              : new Selbst<>(List.of(new KlaerungMelden(BEENDIGUNG_FEHLT)));
      case SchlusswertfristAbgelaufen _ ->
          new Selbst<>(List.of(new KlaerungMelden(SCHLUSSWERT_FEHLT)));
    };
  }

  private Uebergang<Lieferendestatus> antwortVersendet(
      Instant uebertragungszeitpunkt, Fristenrechner rechner) {
    var aktionen = new ArrayList<>(fristen.erledigen(Set.of(ANTWORT_LFA)));
    if (!fristgerecht(uebertragungszeitpunkt, rechner)) {
      return new Weiter<>(
          Lieferendestatus.ZUSTIMMUNG_FINGIERT, mitAntwortklaerung(aktionen, ZUSTIMMUNG_FINGIERT));
    }
    if (!antwortQuittiert) {
      aktionen.add(new FristSetzen(APERAK, rechner.aperak(uebertragungszeitpunkt)));
    }
    return new Weiter<>(
        switch (entscheidung) {
          case Zustimmung _ -> ZUGESTIMMT;
          case Widerspruch _ -> WIDERSPROCHEN;
        },
        aktionen);
  }

  private boolean fristgerecht(Instant uebertragungszeitpunkt, Fristenrechner rechner) {
    return switch (rechner.antwortAltlieferant(anfrage.uebertragungstagAnmeldung())) {
      case Faellig frist -> !uebertragungszeitpunkt.isAfter(frist.faelligUm());
      case KalenderLuecke _ -> true;
    };
  }

  private Uebergang<Lieferendestatus> endeAngekuendigt(LocalDate ende, Fristenrechner rechner) {
    var aktionen = new ArrayList<Aktion>();
    if (status == BELIEFERUNG_BLEIBT) {
      aktionen.add(new VorgangWiedereroeffnen());
    }
    aktionen.addAll(fristen.erledigen(Set.of(BEENDIGUNG)));
    aktionen.addAll(fristen.aufheben(Set.of(ANTWORT_LFA)));
    aktionen.add(new BelieferungBeenden(ende));
    aktionen.add(new FristSetzen(SCHLUSSWERT, rechner.schlusswert(ende, anfrage.messtechnik())));
    if (!ende.equals(anfrage.zuordnungsbeginn())) {
      aktionen.add(new KlaerungMelden(ZUORDNUNGSENDE_UNZULAESSIG));
    }
    if (status == WIDERSPROCHEN || status == BELIEFERUNG_BLEIBT) {
      aktionen.add(new KlaerungMelden(WIDERSPRUCH_UEBERGANGEN));
    }
    return new Weiter<>(ENDE_ANGEKUENDIGT, aktionen);
  }

  private Uebergang<Lieferendestatus> abschliessen(Lieferendestatus ziel, Set<Fristart> erledigt) {
    var aktionen = new ArrayList<>(fristen.abschliessen(erledigt));
    aktionen.add(new VorgangAbschliessen());
    return new Weiter<>(ziel, aktionen);
  }

  private List<Aktion> mitAntwortklaerung(List<Aktion> aktionen, Klaerungsgrund grund) {
    var prioritaet = entscheidung instanceof Widerspruch ? Prioritaet.HOCH : grund.prioritaet();
    var ergaenzt = new ArrayList<>(aktionen);
    ergaenzt.add(new KlaerungMelden(grund, prioritaet));
    return ergaenzt;
  }
}
