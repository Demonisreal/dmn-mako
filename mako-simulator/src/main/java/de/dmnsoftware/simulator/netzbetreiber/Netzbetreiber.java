package de.dmnsoftware.simulator.netzbetreiber;

import de.dmnsoftware.kalender.Werktagskalender;
import de.dmnsoftware.simulator.netzbetreiber.Ablehnungsgrund.AnforderungenNichtErfuellbar;
import de.dmnsoftware.simulator.netzbetreiber.Ablehnungsgrund.KeineMarktkommunikation;
import de.dmnsoftware.simulator.netzbetreiber.Ablehnungsgrund.Vorlauffrist;
import de.dmnsoftware.simulator.netzbetreiber.Ablehnungsgrund.WiderspruchAltlieferant;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Ablehnung;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Abweisung;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Anerkennung;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Beendigung;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Beendigungsanfrage;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Beschaedigt;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Bestaetigung;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.Endantwort;
import de.dmnsoftware.simulator.netzbetreiber.Antwort.ExistierendeZuordnung;
import de.dmnsoftware.simulator.netzbetreiber.Beendigungsantwort.Widerspruch;
import de.dmnsoftware.simulator.netzbetreiber.OffeneAnfrage.WartetAufAltlieferant;
import de.dmnsoftware.simulator.netzbetreiber.OffeneAnfrage.Zurueckgehalten;
import de.dmnsoftware.simulator.verhalten.Ablehnungscode;
import de.dmnsoftware.simulator.verhalten.Antwortmodus;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Ablehnen;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Kaputt;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Normal;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Schweigen;
import de.dmnsoftware.simulator.verhalten.Antwortmodus.Verspaetet;
import de.dmnsoftware.simulator.verhalten.Verhalten;
import de.dmnsoftware.simulator.verhalten.Widerspruchsmodus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

public final class Netzbetreiber {

  private static final String OBJEKT_NICHT_GEFUNDEN = "Z14";

  private static final String BELIEFERUNG_BEREITS_BEENDET = "A30";

  private final Netzgebiet netzgebiet;

  private final Verhalten verhalten;

  private final Supplier<String> vorgangsnummern;

  private final Stichzeiten stichzeiten;

  private final Anmeldepruefung pruefung;

  private final List<OffeneAnfrage> offen = new ArrayList<>();

  private final List<Zurueckgehalten> uebergangen = new ArrayList<>();

  public Netzbetreiber(
      Netzgebiet netzgebiet,
      Werktagskalender kalender,
      Verhalten verhalten,
      Supplier<String> vorgangsnummern) {
    this.netzgebiet = netzgebiet;
    this.verhalten = verhalten;
    this.vorgangsnummern = vorgangsnummern;
    this.stichzeiten = new Stichzeiten(kalender);
    this.pruefung = new Anmeldepruefung(stichzeiten);
  }

  public synchronized List<Antwort> verarbeite(Anmeldung anmeldung) {
    var marktlokation = netzgebiet.marktlokation(anmeldung.malo());
    var antworten = new ArrayList<Antwort>();
    switch (verhalten.aperak()) {
      case ABWEISEN -> {
        return List.of(new Abweisung(anmeldung, OBJEKT_NICHT_GEFUNDEN));
      }
      case NORMAL ->
          antworten.add(
              marktlokation.isPresent()
                  ? new Anerkennung(anmeldung)
                  : new Abweisung(anmeldung, OBJEKT_NICHT_GEFUNDEN));
      case SCHWEIGEN -> {}
    }
    if (marktlokation.isEmpty()) {
      return antworten;
    }
    var modus = verhalten.anmeldung();
    switch (modus) {
      case Schweigen _ -> {}
      case Ablehnen(var code) ->
          antworten.addAll(
              abschliessen(
                  new Ablehnung(anmeldung, erzwungen(code, anmeldung)), Optional.empty(), modus));
      case Normal _, Verspaetet _, Kaputt _ ->
          antworten.addAll(pruefen(anmeldung, marktlokation.get(), modus));
    }
    return antworten;
  }

  public synchronized List<Antwort> verarbeite(Beendigungsantwort antwort) {
    var gefunden =
        offen.stream()
            .filter(WartetAufAltlieferant.class::isInstance)
            .map(WartetAufAltlieferant.class::cast)
            .filter(w -> w.anfrage().vorgangsnummer().equals(antwort.anfrage()))
            .findFirst();
    if (gefunden.isEmpty()) {
      return List.of();
    }
    var wartend = gefunden.get();
    offen.remove(wartend);
    var anmeldung = wartend.anmeldung();
    var altlieferant = wartend.anfrage().altlieferant();
    var fingiert = wartend.frist().filter(antwort.uebertragungszeitpunkt()::isAfter).isPresent();
    var wirksam =
        antwort instanceof Widerspruch(_, var code, _)
            && !fingiert
            && !code.equals(BELIEFERUNG_BEREITS_BEENDET);
    if (wirksam && verhalten.widerspruch() == Widerspruchsmodus.UEBERGEHEN) {
      uebergangen.add(
          new Zurueckgehalten(
              new Bestaetigung(anmeldung, anmeldung.zuordnungsbeginn()),
              Optional.of(altlieferant),
              antwort.uebertragungszeitpunkt(),
              wartend.modus()));
      return List.of();
    }
    Endantwort endantwort =
        wirksam
            ? new Ablehnung(anmeldung, new WiderspruchAltlieferant(altlieferant, antwort.code()))
            : new Bestaetigung(anmeldung, anmeldung.zuordnungsbeginn());
    return entschieden(
        endantwort, Optional.of(altlieferant), wartend.modus(), antwort.uebertragungszeitpunkt());
  }

  public synchronized List<Antwort> tick(Instant jetzt) {
    var antworten = new ArrayList<Antwort>();
    for (var anfrage : List.copyOf(offen)) {
      switch (anfrage) {
        case WartetAufAltlieferant w when w.frist().filter(jetzt::isAfter).isPresent() -> {
          offen.remove(w);
          var anmeldung = w.anmeldung();
          antworten.addAll(
              entschieden(
                  new Bestaetigung(anmeldung, anmeldung.zuordnungsbeginn()),
                  Optional.of(w.anfrage().altlieferant()),
                  w.modus(),
                  jetzt));
        }
        case Zurueckgehalten z when !jetzt.isBefore(z.freigabe()) -> {
          offen.remove(z);
          antworten.addAll(entschieden(z.endantwort(), z.altlieferant(), z.modus(), jetzt));
        }
        case WartetAufAltlieferant _, Zurueckgehalten _ -> {}
      }
    }
    offen.addAll(uebergangen);
    uebergangen.clear();
    return antworten;
  }

  private List<Antwort> pruefen(
      Anmeldung anmeldung, Marktlokation marktlokation, Antwortmodus modus) {
    var laufende =
        offen.stream()
            .map(OffeneAnfrage::anmeldung)
            .filter(a -> a.malo().equals(anmeldung.malo()))
            .findFirst();
    var grund =
        pruefung.pruefe(
            anmeldung,
            marktlokation,
            netzgebiet.zuordnungsermaechtigt(anmeldung.lieferant()),
            laufende);
    if (grund.isPresent()) {
      return entschieden(
          new Ablehnung(anmeldung, grund.get()),
          Optional.empty(),
          modus,
          anmeldung.uebertragungszeitpunkt());
    }
    var zuordnung = marktlokation.zuordnungAm(anmeldung.zuordnungsbeginn());
    if (zuordnung.isEmpty()) {
      return entschieden(
          new Bestaetigung(anmeldung, anmeldung.zuordnungsbeginn()),
          Optional.empty(),
          modus,
          anmeldung.uebertragungszeitpunkt());
    }
    var altlieferant = zuordnung.get().lieferant();
    var uebertragungstag = stichzeiten.uebertragungstag(anmeldung.uebertragungszeitpunkt());
    var anfrage =
        new Beendigungsanfrage(vorgangsnummern.get(), anmeldung, uebertragungstag, altlieferant);
    offen.add(
        new WartetAufAltlieferant(
            anfrage, stichzeiten.antwortAltlieferant(uebertragungstag), modus));
    return List.of(new ExistierendeZuordnung(anmeldung, altlieferant), anfrage);
  }

  private List<Antwort> entschieden(
      Endantwort endantwort, Optional<String> altlieferant, Antwortmodus modus, Instant jetzt) {
    if (modus instanceof Verspaetet(var nach)) {
      var freigabe =
          stichzeiten
              .antwortNetzbetreiber(
                  stichzeiten.uebertragungstag(endantwort.anmeldung().uebertragungszeitpunkt()))
              .map(frist -> frist.plus(nach));
      if (freigabe.filter(jetzt::isBefore).isPresent()) {
        offen.add(new Zurueckgehalten(endantwort, altlieferant, freigabe.get(), modus));
        return List.of();
      }
    }
    return abschliessen(endantwort, altlieferant, modus);
  }

  private List<Antwort> abschliessen(
      Endantwort endantwort, Optional<String> altlieferant, Antwortmodus modus) {
    var antworten = new ArrayList<Antwort>();
    antworten.add(modus instanceof Kaputt(var art) ? new Beschaedigt(endantwort, art) : endantwort);
    if (endantwort instanceof Bestaetigung(var anmeldung, var zuordnungsbeginn)) {
      netzgebiet.zuordnen(anmeldung.malo(), anmeldung.lieferant(), zuordnungsbeginn);
      altlieferant.ifPresent(lfa ->
          antworten.add(
              new Beendigung(vorgangsnummern.get(), anmeldung.malo(), zuordnungsbeginn, lfa)));
    }
    return antworten;
  }

  private Ablehnungsgrund erzwungen(Ablehnungscode code, Anmeldung anmeldung) {
    return switch (code) {
      case A07 -> new Vorlauffrist();
      case A02 -> new KeineMarktkommunikation();
      case A05 -> new AnforderungenNichtErfuellbar();
      case A06 -> pruefung.inBearbeitung(anmeldung);
    };
  }
}
