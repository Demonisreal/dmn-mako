package de.dmnsoftware.mako.messwerte.internal.application;

import static de.dmnsoftware.mako.messwerte.api.Abweisungsgrund.DOKUMENTNUMMER_DOPPELT;
import static de.dmnsoftware.mako.messwerte.api.Abweisungsgrund.EINHEIT_WIDERSPRICHT;
import static de.dmnsoftware.mako.messwerte.api.Abweisungsgrund.STATUSWECHSEL_UNZULAESSIG;
import static de.dmnsoftware.mako.messwerte.api.Abweisungsgrund.STORNO_FUER_LASTGANG;
import static de.dmnsoftware.mako.messwerte.api.Abweisungsgrund.STORNO_OHNE_BEZUG;
import static de.dmnsoftware.mako.messwerte.api.Abweisungsgrund.TECHNISCH;
import static de.dmnsoftware.mako.messwerte.api.Abweisungsgrund.VERSION_WIDERSPRUECHLICH;
import static de.dmnsoftware.mako.messwerte.api.Abweisungsgrund.ZAEHLERSTAND_OHNE_STORNO;
import static de.dmnsoftware.mako.messwerte.api.Abweisungsgrund.ZEITRAUM_AUSSERHALB_FENSTER;

import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import de.dmnsoftware.mako.messwerte.api.ImportierteZeitreihe;
import de.dmnsoftware.mako.messwerte.api.MesswertUnplausibel;
import de.dmnsoftware.mako.messwerte.api.Messwertart;
import de.dmnsoftware.mako.messwerte.api.MesswerteImportiert;
import de.dmnsoftware.mako.messwerte.api.MesswertlieferungAbgewiesen;
import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Leseergebnis;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Lieferung;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Lieferungsteil;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Zeitreihenschluessel;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.Befund;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.OffenerBefund;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.Plausibilisierung;
import de.dmnsoftware.mako.messwerte.internal.domain.version.Versionsentscheidung;
import de.dmnsoftware.mako.messwerte.internal.domain.version.Versionsstand;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Energiemenge;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zaehlerstand;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class Lieferungsverarbeitung {

  private static final Logger log = LoggerFactory.getLogger(Lieferungsverarbeitung.class);
  private static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");
  private static final List<Duration> PAUSEN =
      List.of(Duration.ofMinutes(1), Duration.ofMinutes(5));
  private static final Duration STORNO_PAUSE = Duration.ofMinutes(10);
  private static final Duration PARTITION_PAUSE = Duration.ofMinutes(5);
  private static final int MARKTLOKATION_LAENGE = 11;

  private final Importposten importposten;
  private final Lieferungen lieferungen;
  private final Messwerte messwerte;
  private final Befunde befunde;
  private final Partitionspflege partitionspflege;
  private final Plausibilisierung plausibilisierung;
  private final Importregeln regeln;
  private final Clock uhr;

  Lieferungsverarbeitung(
      Importposten importposten,
      Lieferungen lieferungen,
      Messwerte messwerte,
      Befunde befunde,
      Partitionspflege partitionspflege,
      Plausibilisierung plausibilisierung,
      Importregeln regeln,
      Clock uhr) {
    this.importposten = importposten;
    this.lieferungen = lieferungen;
    this.messwerte = messwerte;
    this.befunde = befunde;
    this.partitionspflege = partitionspflege;
    this.plausibilisierung = plausibilisierung;
    this.regeln = regeln;
    this.uhr = uhr;
  }

  public List<Object> verarbeite(
      Postenlesung lesung, Map<Zeitreihenschluessel, Zeitreihe> zeitreihen) {
    var posten = lesung.posten();
    return switch (lesung.lesung()) {
      case Leseergebnis.Unverwertbar unverwertbar -> {
        importposten.abschliessen(
            posten, new Postenausgang.Abgewiesen(unverwertbar.grund(), Optional.empty()));
        yield List.of(abgewiesen(posten, unverwertbar.grund(), Optional.empty()));
      }
      case Leseergebnis.Gelesen gelesen ->
          new Vorgang(posten, gelesen.lieferung(), gelesen.inhaltSha256(), zeitreihen)
              .verarbeiten();
    };
  }

  public List<Object> fehlschlag(Posten posten, RuntimeException ausnahme) {
    int versuch = posten.versuche() + 1;
    log.warn(
        "Posten {} der Nachricht {} im {}. Versuch gescheitert",
        posten.id(),
        posten.nachricht(),
        versuch,
        ausnahme);
    if (versuch <= PAUSEN.size()) {
      importposten.abschliessen(
          posten,
          new Postenausgang.Gescheitert(
              ausnahme.getClass().getSimpleName(), Instant.now(uhr).plus(PAUSEN.get(versuch - 1))));
      return List.of();
    }
    importposten.abschliessen(posten, new Postenausgang.Fehlgeschlagen());
    return List.of(abgewiesen(posten, TECHNISCH, Optional.empty()));
  }

  private static MesswertlieferungAbgewiesen abgewiesen(
      Posten posten, Abweisungsgrund grund, Optional<UUID> bezug) {
    return new MesswertlieferungAbgewiesen(
        UUID.randomUUID(), posten.mandant(), posten.nachricht(), grund, bezug);
  }

  private final class Vorgang {

    private final Posten posten;
    private final Lieferung lieferung;
    private final String inhaltSha256;
    private final Map<Zeitreihenschluessel, Zeitreihe> zeitreihen;
    private final Instant jetzt = Instant.now(uhr);
    private final List<Object> ereignisse = new ArrayList<>();

    Vorgang(
        Posten posten,
        Lieferung lieferung,
        String inhaltSha256,
        Map<Zeitreihenschluessel, Zeitreihe> zeitreihen) {
      this.posten = posten;
      this.lieferung = lieferung;
      this.inhaltSha256 = inhaltSha256;
      this.zeitreihen = zeitreihen;
    }

    List<Object> verarbeiten() {
      if (lieferung instanceof Lieferung.Lastganglieferung lastgang) {
        var monate =
            lastgang.teile().stream()
                .flatMap(teil -> teil.werte().stream())
                .map(wert -> YearMonth.from(wert.beginn().atZone(DEUTSCHE_ZEIT)))
                .distinct()
                .toList();
        if (!monate.stream().allMatch(partitionspflege::imFenster)) {
          return abweisen(ZEITRAUM_AUSSERHALB_FENSTER, Optional.empty());
        }
        if (!monate.stream().allMatch(partitionspflege::vorhanden)) {
          partitionspflege.anstossen();
          return abschliessen(new Postenausgang.Zurueckgestellt(jetzt.plus(PARTITION_PAUSE)));
        }
      }
      var kopf = lieferung.kopf();
      var bestand =
          lieferungen.zumDokument(kopf.mandant(), kopf.absender(), kopf.dokumentennummer());
      if (bestand.isPresent()) {
        return dokumentVorhanden(bestand.get());
      }
      if (teile().stream()
          .anyMatch(teil -> !zeitreihe(teil.schluessel()).einheit().equals(teil.einheit()))) {
        return abweisen(EINHEIT_WIDERSPRICHT, Optional.empty());
      }
      return switch (lieferung) {
        case Lieferung.Stornolieferung storno -> storno(storno);
        case Lieferung.Lastganglieferung lastgang -> lastgang(lastgang);
        case Lieferung.Zaehlerstandslieferung staende -> zaehlerstaende(staende);
        case Lieferung.Energiemengenlieferung mengen -> energiemengen(mengen);
      };
    }

    private List<Object> lastgang(Lieferung.Lastganglieferung lastgang) {
      var entscheidungen = new ArrayList<Versionsentscheidung>();
      for (var teil : lastgang.teile()) {
        var zeitreihe = zeitreihe(teil.schluessel());
        if (lieferungen.ueberschneidend(zeitreihe.id(), teil.zeitraum()).isEmpty()) {
          entscheidungen.add(new Versionsentscheidung.Neu());
        } else {
          var stand = new Versionsstand(messwerte.versionen(zeitreihe.id(), teil.zeitraum()));
          entscheidungen.add(stand.entscheiden(lastgang.kopf().version(), teil.werte()));
        }
      }
      var gesamt = Versionsentscheidung.fuerGanzeLieferung(entscheidungen);
      if (gesamt.isPresent()) {
        return switch (gesamt.get()) {
          case Versionsentscheidung.Widerspruch widerspruch ->
              abweisen(VERSION_WIDERSPRUECHLICH, Optional.of(widerspruch.bezugsnachricht()));
          case Versionsentscheidung.Unzulaessig unzulaessig ->
              abweisen(STATUSWECHSEL_UNZULAESSIG, Optional.of(unzulaessig.bezugsnachricht()));
          case Versionsentscheidung.Dublette dublette ->
              abschliessen(new Postenausgang.Dublette(dublette.lieferung()));
          default -> throw new IllegalStateException("Nicht für die ganze Lieferung: " + gesamt);
        };
      }
      var lieferungId = importieren(Optional.of(lastgang.meldepunkt()), Messwertart.LASTGANG);
      if (lieferungId.isEmpty()) {
        return nachKonflikt();
      }
      long id = lieferungId.get();
      var abschnitte = new ArrayList<Abschnitt>();
      var importiert = new ArrayList<ImportierteZeitreihe>();
      boolean korrektur = false;
      for (int i = 0; i < lastgang.teile().size(); i++) {
        var teil = lastgang.teile().get(i);
        var zeitreihe = zeitreihe(teil.schluessel());
        var entscheidung = entscheidungen.get(i);
        messwerte.anhaengen(zeitreihe, id, lastgang.kopf().version(), teil.werte());
        messwerte.zusatzangabenAnlegen(
            zeitreihe,
            id,
            teil.werte().stream()
                .flatMap(wert -> wert.zusatzangaben().stream())
                .distinct()
                .toList());
        abschnitte.add(abschnitt(id, zeitreihe, teil));
        switch (entscheidung) {
          case Versionsentscheidung.Korrektur neueVersion -> {
            korrektur = true;
            schliessen(
                zeitreihe,
                Plausibilisierung.nachKorrektur(
                    befunde.offen(zeitreihe.id(), Plausibilisierung.NACH_KORREKTUR_NEU),
                    teil.zeitraum()));
            eroeffnen(zeitreihe, id, plausibilisierung.lastgang(id, teil.werte()));
            eroeffnen(
                zeitreihe,
                id,
                Plausibilisierung.korrekturgrundFehlt(id, neueVersion.ohneKorrekturgrund()).stream()
                    .toList());
          }
          case Versionsentscheidung.VerspaeteteVersion verspaetet -> {
            eroeffnen(
                zeitreihe,
                id,
                Plausibilisierung.versionNachtraeglichUnzulaessig(
                        id, verspaetet.nachtraeglichUnzulaessig())
                    .stream()
                    .toList());
            eroeffnen(
                zeitreihe,
                id,
                Plausibilisierung.korrekturgrundFehlt(id, verspaetet.ohneKorrekturgrund()).stream()
                    .toList());
          }
          default -> eroeffnen(zeitreihe, id, plausibilisierung.lastgang(id, teil.werte()));
        }
        importiert.add(
            importierteZeitreihe(
                teil, "", !(entscheidung instanceof Versionsentscheidung.VerspaeteteVersion)));
      }
      lieferungen.zuordnen(abschnitte);
      return erledigt(id, Messwertart.LASTGANG, lastgang.meldepunkt(), korrektur, importiert);
    }

    private List<Object> zaehlerstaende(Lieferung.Zaehlerstandslieferung staende) {
      var neue = new ArrayList<Lieferungsteil<Zaehlerstand>>();
      Optional<Long> gleich = Optional.empty();
      for (var teil : staende.teile()) {
        var stand = teil.werte().getFirst();
        var gespeichert =
            messwerte.gueltigerStand(zeitreihe(teil.schluessel()).id(), stand.zeitpunkt());
        if (gespeichert.isEmpty()) {
          neue.add(teil);
        } else if (gespeichert.get().stand().wert().compareTo(stand.wert()) == 0) {
          gleich = Optional.of(gespeichert.get().lieferung());
        } else {
          return abweisen(ZAEHLERSTAND_OHNE_STORNO, Optional.empty());
        }
      }
      if (neue.isEmpty()) {
        return abschliessen(new Postenausgang.Dublette(gleich.orElseThrow()));
      }
      var lieferungId = importieren(Optional.of(staende.meldepunkt()), Messwertart.ZAEHLERSTAND);
      if (lieferungId.isEmpty()) {
        return nachKonflikt();
      }
      long id = lieferungId.get();
      var abschnitte = new ArrayList<Abschnitt>();
      var importiert = new ArrayList<ImportierteZeitreihe>();
      for (var teil : neue) {
        var zeitreihe = zeitreihe(teil.schluessel());
        var stand = teil.werte().getFirst();
        if (!messwerte.zaehlerstandAnlegen(zeitreihe, id, stand)) {
          throw new IllegalStateException("Zählerstand trotz Sperre belegt: " + teil.schluessel());
        }
        messwerte.zusatzangabenAnlegen(zeitreihe, id, stand.zusatzangaben());
        abschnitte.add(abschnitt(id, zeitreihe, teil));
        eroeffnen(
            zeitreihe,
            id,
            plausibilisierung.zaehlerstand(
                id, stand, messwerte.vorwerte(zeitreihe.id(), stand.zeitpunkt(), 2)));
        importiert.add(importierteZeitreihe(teil, teil.schluessel().geraet(), true));
      }
      lieferungen.zuordnen(abschnitte);
      return erledigt(id, Messwertart.ZAEHLERSTAND, staende.meldepunkt(), false, importiert);
    }

    private List<Object> energiemengen(Lieferung.Energiemengenlieferung mengen) {
      var neue = new ArrayList<Lieferungsteil<Energiemenge>>();
      Optional<Long> gleich = Optional.empty();
      for (var teil : mengen.teile()) {
        var zeitreihe = zeitreihe(teil.schluessel());
        var offen = new ArrayList<Energiemenge>();
        for (var menge : teil.werte()) {
          var gespeichert =
              messwerte.gueltigeMenge(zeitreihe.id(), new Zeitraum(menge.beginn(), menge.ende()));
          if (gespeichert.isEmpty()) {
            offen.add(menge);
          } else if (gespeichert.get().menge().wert().compareTo(menge.wert()) == 0) {
            gleich = Optional.of(gespeichert.get().lieferung());
          } else {
            return abweisen(ZAEHLERSTAND_OHNE_STORNO, Optional.empty());
          }
        }
        if (!offen.isEmpty()) {
          neue.add(
              new Lieferungsteil<>(
                  teil.schluessel(),
                  teil.einheit(),
                  new Zeitraum(
                      offen.getFirst().beginn(),
                      offen.stream().map(Energiemenge::ende).max(Instant::compareTo).orElseThrow()),
                  offen));
        }
      }
      if (neue.isEmpty()) {
        return abschliessen(new Postenausgang.Dublette(gleich.orElseThrow()));
      }
      var lieferungId = importieren(Optional.of(mengen.meldepunkt()), Messwertart.ENERGIEMENGE);
      if (lieferungId.isEmpty()) {
        return nachKonflikt();
      }
      long id = lieferungId.get();
      boolean anMarktlokation = mengen.meldepunkt().length() == MARKTLOKATION_LAENGE;
      var abschnitte = new ArrayList<Abschnitt>();
      var importiert = new ArrayList<ImportierteZeitreihe>();
      for (var teil : neue) {
        var zeitreihe = zeitreihe(teil.schluessel());
        for (var menge : teil.werte()) {
          if (!messwerte.energiemengeAnlegen(zeitreihe, id, menge)) {
            throw new IllegalStateException(
                "Energiemenge trotz Sperre belegt: " + teil.schluessel());
          }
          messwerte.zusatzangabenAnlegen(zeitreihe, id, menge.zusatzangaben());
          eroeffnen(
              zeitreihe,
              id,
              plausibilisierung.energiemenge(
                  id, menge, anMarktlokation, mengen.korrekturenergiemenge()));
        }
        abschnitte.add(abschnitt(id, zeitreihe, teil));
        importiert.add(importierteZeitreihe(teil, "", true));
      }
      lieferungen.zuordnen(abschnitte);
      return erledigt(id, Messwertart.ENERGIEMENGE, mengen.meldepunkt(), false, importiert);
    }

    private List<Object> storno(Lieferung.Stornolieferung storno) {
      var kopf = storno.kopf();
      var original =
          lieferungen
              .zumDokument(kopf.mandant(), kopf.absender(), storno.stornierteDokumentennummer())
              .filter(bestand -> !bestand.art().equals("STORNO"));
      if (original.isEmpty()) {
        return jetzt.isBefore(posten.angelegtUm().plus(regeln.stornoWartezeit()))
            ? abschliessen(new Postenausgang.Zurueckgestellt(jetzt.plus(STORNO_PAUSE)))
            : abweisen(STORNO_OHNE_BEZUG, Optional.empty());
      }
      var bezug = original.get();
      if (bezug.status().equals("STORNIERT")) {
        return abschliessen(new Postenausgang.Dublette(bezug.id()));
      }
      if (bezug.art().equals(Messwertart.LASTGANG.name())) {
        return abweisen(STORNO_FUER_LASTGANG, Optional.empty());
      }
      var lieferungId = importieren(Optional.empty(), "STORNO", "IMPORTIERT", Optional.empty());
      if (lieferungId.isEmpty()) {
        return nachKonflikt();
      }
      lieferungen.stornieren(bezug.id(), lieferungId.get());
      messwerte.stornieren(bezug.id());
      for (var zeitreiheId : bezug.zeitreihen()) {
        var zeitreihe = zeitreiheMitId(zeitreiheId);
        schliessen(
            zeitreihe,
            Plausibilisierung.nachStorno(
                befunde.offen(zeitreiheId, EnumSet.allOf(Plausibilitaetsregel.class)), bezug.id()));
      }
      return abschliessen(new Postenausgang.Erledigt(lieferungId.get()));
    }

    private List<Object> dokumentVorhanden(Bestandslieferung bestand) {
      if (bestand.inhaltSha256().equals(inhaltSha256)) {
        return abschliessen(new Postenausgang.Dublette(bestand.id()));
      }
      return abweisen(DOKUMENTNUMMER_DOPPELT, Optional.of(bestand.nachricht()));
    }

    private List<Object> nachKonflikt() {
      var kopf = lieferung.kopf();
      return dokumentVorhanden(
          lieferungen
              .zumDokument(kopf.mandant(), kopf.absender(), kopf.dokumentennummer())
              .orElseThrow(() ->
                  new IllegalStateException("Lieferung abgelehnt, aber kein Bestand: " + kopf)));
    }

    private Optional<Long> importieren(Optional<String> meldepunkt, Messwertart art) {
      return importieren(meldepunkt, art.name(), "IMPORTIERT", Optional.empty());
    }

    private Optional<Long> importieren(
        Optional<String> meldepunkt, String art, String status, Optional<Abweisungsgrund> grund) {
      return lieferungen.anlegen(
          new NeueLieferung(lieferung.kopf(), meldepunkt, art, status, grund, inhaltSha256, jetzt));
    }

    private List<Object> abweisen(Abweisungsgrund grund, Optional<UUID> bezug) {
      var id =
          importieren(meldepunkt(), art(), "ABGEWIESEN", Optional.of(grund))
              .orElseThrow(() -> new IllegalStateException("Abweisung nicht gespeichert"));
      importposten.abschliessen(posten, new Postenausgang.Abgewiesen(grund, Optional.of(id)));
      ereignisse.add(abgewiesen(posten, grund, bezug));
      return ereignisse;
    }

    private List<Object> erledigt(
        long id,
        Messwertart art,
        String meldepunkt,
        boolean korrektur,
        List<ImportierteZeitreihe> importiert) {
      importposten.abschliessen(posten, new Postenausgang.Erledigt(id));
      ereignisse.add(
          new MesswerteImportiert(
              UUID.randomUUID(),
              posten.mandant(),
              posten.nachricht(),
              meldepunkt,
              art,
              lieferung.kopf().version(),
              korrektur,
              jetzt,
              importiert));
      return ereignisse;
    }

    private List<Object> abschliessen(Postenausgang ausgang) {
      importposten.abschliessen(posten, ausgang);
      return ereignisse;
    }

    private void eroeffnen(Zeitreihe zeitreihe, long lieferungId, List<Befund> neue) {
      for (var befund : neue) {
        befunde
            .eroeffnen(new NeuerBefund(zeitreihe, Optional.of(lieferungId), befund, jetzt))
            .ifPresent(id ->
                ereignisse.add(
                    unplausibel(
                        zeitreihe,
                        id,
                        befund.regel(),
                        new Zeitraum(befund.beginn(), befund.ende()),
                        befund.anzahl(),
                        false)));
      }
    }

    private void schliessen(Zeitreihe zeitreihe, List<OffenerBefund> geschlossen) {
      if (geschlossen.isEmpty()) {
        return;
      }
      befunde.schliessen(geschlossen.stream().map(OffenerBefund::id).toList(), jetzt);
      for (var befund : geschlossen) {
        ereignisse.add(
            unplausibel(
                zeitreihe,
                befund.id(),
                befund.regel(),
                new Zeitraum(befund.beginn(), befund.ende()),
                befund.anzahl(),
                true));
      }
    }

    private MesswertUnplausibel unplausibel(
        Zeitreihe zeitreihe,
        long befund,
        Plausibilitaetsregel regel,
        Zeitraum bereich,
        int anzahl,
        boolean geschlossen) {
      return new MesswertUnplausibel(
          UUID.randomUUID(),
          posten.mandant(),
          befund,
          Optional.of(posten.nachricht()),
          zeitreihe.schluessel().meldepunkt(),
          zeitreihe.schluessel().obis(),
          regel,
          bereich.beginn(),
          bereich.ende(),
          anzahl,
          jetzt,
          geschlossen);
    }

    private Abschnitt abschnitt(long id, Zeitreihe zeitreihe, Lieferungsteil<?> teil) {
      return new Abschnitt(
          posten.mandant(), id, zeitreihe.id(), teil.zeitraum(), teil.werte().size());
    }

    private ImportierteZeitreihe importierteZeitreihe(
        Lieferungsteil<?> teil, String geraet, boolean aktuell) {
      return new ImportierteZeitreihe(
          teil.schluessel().obis(),
          Optional.of(geraet).filter(nummer -> !nummer.isEmpty()),
          teil.zeitraum().beginn(),
          teil.zeitraum().ende(),
          teil.werte().size(),
          aktuell);
    }

    private List<? extends Lieferungsteil<?>> teile() {
      return switch (lieferung) {
        case Lieferung.Lastganglieferung lastgang -> lastgang.teile();
        case Lieferung.Zaehlerstandslieferung staende -> staende.teile();
        case Lieferung.Energiemengenlieferung mengen -> mengen.teile();
        case Lieferung.Stornolieferung _ -> List.of();
      };
    }

    private Optional<String> meldepunkt() {
      return switch (lieferung) {
        case Lieferung.Lastganglieferung lastgang -> Optional.of(lastgang.meldepunkt());
        case Lieferung.Zaehlerstandslieferung staende -> Optional.of(staende.meldepunkt());
        case Lieferung.Energiemengenlieferung mengen -> Optional.of(mengen.meldepunkt());
        case Lieferung.Stornolieferung _ -> Optional.empty();
      };
    }

    private String art() {
      return switch (lieferung) {
        case Lieferung.Lastganglieferung _ -> Messwertart.LASTGANG.name();
        case Lieferung.Zaehlerstandslieferung _ -> Messwertart.ZAEHLERSTAND.name();
        case Lieferung.Energiemengenlieferung _ -> Messwertart.ENERGIEMENGE.name();
        case Lieferung.Stornolieferung _ -> "STORNO";
      };
    }

    private Zeitreihe zeitreihe(Zeitreihenschluessel schluessel) {
      var zeitreihe = zeitreihen.get(schluessel);
      if (zeitreihe == null) {
        throw new IllegalStateException("Zeitreihe nicht gesperrt: " + schluessel);
      }
      return zeitreihe;
    }

    private Zeitreihe zeitreiheMitId(long id) {
      return zeitreihen.values().stream()
          .filter(zeitreihe -> zeitreihe.id() == id)
          .findFirst()
          .orElseThrow(() -> new IllegalStateException("Zeitreihe nicht gesperrt: " + id));
    }
  }
}
