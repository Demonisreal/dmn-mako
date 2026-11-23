package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.domain.ersatz.Ersatzwert;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Zeitreihenschluessel;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.OffenerBefund;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.Vorwert;
import de.dmnsoftware.mako.messwerte.internal.domain.version.Wertversion;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Energiemenge;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zaehlerstand;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

final class Testlager
    implements Importposten,
        Zeitreihen,
        Lieferungen,
        Messwerte,
        Befunde,
        Ersatzwerte,
        Partitionen,
        Laufsperre {

  static final class Postenzeile {
    Posten posten;
    String status = "OFFEN";
    String grund;
    Long lieferung;

    Postenzeile(Posten posten) {
      this.posten = posten;
    }

    @Override
    public String toString() {
      return (status + " " + posten.versuche() + " " + (grund == null ? "" : grund)).strip();
    }
  }

  static final class Lieferungszeile {
    final long id;
    final NeueLieferung neu;
    String status;
    Long storniertDurch;

    Lieferungszeile(long id, NeueLieferung neu) {
      this.id = id;
      this.neu = neu;
      this.status = neu.status();
    }

    boolean belegt() {
      return status.equals("IMPORTIERT") || status.equals("STORNIERT");
    }
  }

  record Wert(long zeitreihe, Instant version, long lieferung, Viertelstundenwert wert) {}

  record Stand(long zeitreihe, long lieferung, Zaehlerstand stand, boolean[] storniert) {}

  record Menge(long zeitreihe, long lieferung, Energiemenge menge, boolean[] storniert) {}

  static final class Befundzeile {
    final long id;
    final NeuerBefund neu;
    boolean offen = true;
    Instant geschlossenUm;

    Befundzeile(long id, NeuerBefund neu) {
      this.id = id;
      this.neu = neu;
    }
  }

  final Map<Long, Postenzeile> posten = new LinkedHashMap<>();
  final Map<Zeitreihenschluessel, Zeitreihe> zeitreihen = new LinkedHashMap<>();
  final List<Lieferungszeile> lieferungen = new ArrayList<>();
  final List<Abschnitt> abschnitte = new ArrayList<>();
  final List<Wert> werte = new ArrayList<>();
  final List<Stand> staende = new ArrayList<>();
  final List<Menge> mengen = new ArrayList<>();
  final List<Zusatzangabe> zusatzangaben = new ArrayList<>();
  final List<Befundzeile> befunde = new ArrayList<>();
  final Map<String, Ersatzwert> ersatzwerte = new LinkedHashMap<>();
  final Set<YearMonth> partitionen = new HashSet<>();
  boolean sperreFrei = true;
  private long naechsteId = 1;

  Postenzeile zeile(UUID nachricht) {
    return posten.values().stream()
        .filter(zeile -> zeile.posten.nachricht().equals(nachricht))
        .findFirst()
        .orElseThrow();
  }

  List<Befundzeile> offeneBefunde() {
    return befunde.stream().filter(zeile -> zeile.offen).toList();
  }

  @Override
  public boolean anlegen(Neuerposten neu) {
    if (posten.values().stream()
        .anyMatch(zeile -> zeile.posten.nachricht().equals(neu.nachricht()))) {
      return false;
    }
    long id = naechsteId++;
    var zeile =
        new Postenzeile(
            new Posten(
                id,
                neu.mandant(),
                neu.nachricht(),
                neu.interchange(),
                neu.pruefidentifikator(),
                0,
                neu.angelegtUm(),
                neu.angelegtUm()));
    neu.abgewiesen()
        .ifPresent(grund -> {
          zeile.status = "ABGEWIESEN";
          zeile.grund = grund.name();
        });
    posten.put(id, zeile);
    return true;
  }

  @Override
  public List<Posten> beanspruchen(Instant jetzt, int hoechstens) {
    return posten.values().stream()
        .filter(zeile -> zeile.status.equals("OFFEN") && !zeile.posten.faelligUm().isAfter(jetzt))
        .map(zeile -> zeile.posten)
        .sorted(Comparator.comparing(Posten::faelligUm).thenComparing(Posten::id))
        .limit(hoechstens)
        .toList();
  }

  @Override
  public boolean faellig(Instant jetzt) {
    return !beanspruchen(jetzt, 1).isEmpty();
  }

  @Override
  public void abschliessen(Posten bearbeitet, Postenausgang ausgang) {
    var zeile = posten.get(bearbeitet.id());
    if (!zeile.status.equals("OFFEN")) {
      return;
    }
    var alt = zeile.posten;
    switch (ausgang) {
      case Postenausgang.Erledigt erledigt -> {
        zeile.status = "ERLEDIGT";
        zeile.lieferung = erledigt.lieferung();
      }
      case Postenausgang.Dublette dublette -> {
        zeile.status = "DUBLETTE";
        zeile.lieferung = dublette.lieferung();
      }
      case Postenausgang.Abgewiesen abgewiesen -> {
        zeile.status = "ABGEWIESEN";
        zeile.grund = abgewiesen.grund().name();
        zeile.lieferung = abgewiesen.lieferung().orElse(null);
      }
      case Postenausgang.Zurueckgestellt zurueck ->
          zeile.posten = mit(alt, alt.versuche(), zurueck.faelligUm());
      case Postenausgang.Gescheitert gescheitert -> {
        zeile.posten = mit(alt, alt.versuche() + 1, gescheitert.faelligUm());
        zeile.grund = gescheitert.grund();
      }
      case Postenausgang.Fehlgeschlagen _ -> {
        zeile.posten = mit(alt, alt.versuche() + 1, alt.faelligUm());
        zeile.status = "FEHLGESCHLAGEN";
        zeile.grund = "TECHNISCH";
      }
    }
  }

  private static Posten mit(Posten alt, int versuche, Instant faellig) {
    return new Posten(
        alt.id(),
        alt.mandant(),
        alt.nachricht(),
        alt.interchange(),
        alt.pruefidentifikator(),
        versuche,
        faellig,
        alt.angelegtUm());
  }

  @Override
  public boolean erneutOeffnen(String mandant, UUID nachricht, Instant jetzt) {
    for (var zeile : posten.values()) {
      if (zeile.posten.mandant().equals(mandant)
          && zeile.posten.nachricht().equals(nachricht)
          && (zeile.status.equals("ABGEWIESEN") || zeile.status.equals("FEHLGESCHLAGEN"))) {
        zeile.status = "OFFEN";
        zeile.grund = null;
        zeile.lieferung = null;
        zeile.posten = mit(zeile.posten, 0, jetzt);
        return true;
      }
    }
    return false;
  }

  @Override
  public int offen() {
    return (int) posten.values().stream().filter(zeile -> zeile.status.equals("OFFEN")).count();
  }

  @Override
  public int fehlgeschlagen() {
    return (int)
        posten.values().stream().filter(zeile -> zeile.status.equals("FEHLGESCHLAGEN")).count();
  }

  @Override
  public List<Zeitreihe> anlegen(List<NeueZeitreihe> neue, Instant jetzt) {
    for (var neu : neue) {
      zeitreihen.computeIfAbsent(
          neu.schluessel(), schluessel -> new Zeitreihe(naechsteId++, schluessel, neu.einheit()));
    }
    return neue.stream().map(neu -> zeitreihen.get(neu.schluessel())).distinct().toList();
  }

  @Override
  public List<Zeitreihe> sperren(Collection<Long> ids) {
    return zeitreihen.values().stream().filter(zeitreihe -> ids.contains(zeitreihe.id())).toList();
  }

  @Override
  public List<String> mandanten() {
    return zeitreihen.keySet().stream().map(Zeitreihenschluessel::mandant).distinct().toList();
  }

  @Override
  public Optional<Long> anlegen(NeueLieferung neu) {
    var zeile = new Lieferungszeile(naechsteId, neu);
    if (zeile.belegt()
        && lieferungen.stream()
            .filter(Lieferungszeile::belegt)
            .anyMatch(bestand ->
                bestand.neu.kopf().nachricht().equals(neu.kopf().nachricht())
                    || dokument(bestand.neu).equals(dokument(neu)))) {
      return Optional.empty();
    }
    naechsteId++;
    lieferungen.add(zeile);
    return Optional.of(zeile.id);
  }

  private static List<String> dokument(NeueLieferung lieferung) {
    var kopf = lieferung.kopf();
    return List.of(kopf.mandant(), kopf.absender(), kopf.dokumentennummer());
  }

  Lieferungszeile lieferung(UUID nachricht) {
    return lieferungen.stream()
        .filter(zeile -> zeile.neu.kopf().nachricht().equals(nachricht))
        .reduce((erste, letzte) -> letzte)
        .orElseThrow();
  }

  @Override
  public Optional<Bestandslieferung> zumDokument(
      String mandant, String absender, String dokumentennummer) {
    return lieferungen.stream()
        .filter(Lieferungszeile::belegt)
        .filter(zeile -> dokument(zeile.neu).equals(List.of(mandant, absender, dokumentennummer)))
        .findFirst()
        .map(zeile ->
            new Bestandslieferung(
                zeile.id,
                zeile.neu.kopf().nachricht(),
                zeile.neu.art(),
                zeile.status,
                zeile.neu.inhaltSha256(),
                abschnitte.stream()
                    .filter(abschnitt -> abschnitt.lieferung() == zeile.id)
                    .map(Abschnitt::zeitreihe)
                    .toList()));
  }

  @Override
  public void zuordnen(List<Abschnitt> neue) {
    abschnitte.addAll(neue);
  }

  @Override
  public List<Abschnitt> ueberschneidend(long zeitreihe, Zeitraum zeitraum) {
    return abschnitte.stream()
        .filter(abschnitt -> abschnitt.zeitreihe() == zeitreihe)
        .filter(abschnitt -> abschnitt.zeitraum().ueberschneidet(zeitraum))
        .filter(abschnitt -> status(abschnitt.lieferung()).equals("IMPORTIERT"))
        .toList();
  }

  private String status(long lieferung) {
    return lieferungen.stream()
        .filter(zeile -> zeile.id == lieferung)
        .findFirst()
        .orElseThrow()
        .status;
  }

  @Override
  public void stornieren(long lieferung, long storno) {
    lieferungen.stream()
        .filter(zeile -> zeile.id == lieferung && zeile.status.equals("IMPORTIERT"))
        .forEach(zeile -> {
          zeile.status = "STORNIERT";
          zeile.storniertDurch = storno;
        });
  }

  @Override
  public List<Abdeckung> abdeckung(String mandant, Instant endeNach) {
    Map<Zeitreihe, List<Zeitraum>> abgedeckt = new LinkedHashMap<>();
    for (var abschnitt : abschnitte) {
      var zeitreihe =
          zeitreihen.values().stream()
              .filter(kandidat -> kandidat.id() == abschnitt.zeitreihe())
              .findFirst()
              .orElseThrow();
      if (abschnitt.mandant().equals(mandant)
          && abschnitt.zeitraum().ende().isAfter(endeNach)
          && status(abschnitt.lieferung()).equals("IMPORTIERT")
          && zeitreihe.schluessel().art().name().equals("LASTGANG")) {
        abgedeckt.computeIfAbsent(zeitreihe, _ -> new ArrayList<>()).add(abschnitt.zeitraum());
      }
    }
    return abgedeckt.entrySet().stream()
        .map(eintrag -> new Abdeckung(eintrag.getKey(), eintrag.getValue()))
        .toList();
  }

  @Override
  public void anhaengen(
      Zeitreihe zeitreihe, long lieferung, Instant version, List<Viertelstundenwert> neue) {
    for (var wert : neue) {
      if (werte.stream()
          .anyMatch(alt ->
              alt.zeitreihe() == zeitreihe.id()
                  && alt.wert().beginn().equals(wert.beginn())
                  && alt.version().equals(version))) {
        throw new IllegalStateException("Messwert doppelt");
      }
      werte.add(new Wert(zeitreihe.id(), version, lieferung, wert));
    }
  }

  @Override
  public List<Wertversion> versionen(long zeitreihe, Zeitraum zeitraum) {
    return imBereich(zeitreihe, zeitraum)
        .map(wert ->
            new Wertversion(
                wert.wert().beginn(),
                wert.version(),
                wert.wert().status(),
                wert.wert().wert(),
                wert.lieferung(),
                lieferungen.stream()
                    .filter(zeile -> zeile.id == wert.lieferung())
                    .findFirst()
                    .orElseThrow()
                    .neu
                    .kopf()
                    .nachricht()))
        .toList();
  }

  @Override
  public List<Viertelstundenwert> aktuelle(long zeitreihe, Zeitraum zeitraum) {
    Map<Instant, Wert> aktuell = new HashMap<>();
    imBereich(zeitreihe, zeitraum)
        .forEach(wert ->
            aktuell.merge(
                wert.wert().beginn(),
                wert,
                (alt, neu) -> neu.version().isAfter(alt.version()) ? neu : alt));
    return aktuell.values().stream()
        .map(Wert::wert)
        .sorted(Comparator.comparing(Viertelstundenwert::beginn))
        .toList();
  }

  private java.util.stream.Stream<Wert> imBereich(long zeitreihe, Zeitraum zeitraum) {
    return werte.stream()
        .filter(wert -> wert.zeitreihe() == zeitreihe)
        .filter(wert -> !wert.wert().beginn().isBefore(zeitraum.beginn()))
        .filter(wert -> wert.wert().beginn().isBefore(zeitraum.ende()));
  }

  @Override
  public boolean zaehlerstandAnlegen(Zeitreihe zeitreihe, long lieferung, Zaehlerstand stand) {
    if (gueltigerStand(zeitreihe.id(), stand.zeitpunkt()).isPresent()) {
      return false;
    }
    staende.add(new Stand(zeitreihe.id(), lieferung, stand, new boolean[1]));
    return true;
  }

  @Override
  public Optional<Vorwert> gueltigerStand(long zeitreihe, Instant zeitpunkt) {
    return staende.stream()
        .filter(stand -> stand.zeitreihe() == zeitreihe && !stand.storniert()[0])
        .filter(stand -> stand.stand().zeitpunkt().equals(zeitpunkt))
        .findFirst()
        .map(stand -> new Vorwert(stand.lieferung(), stand.stand()));
  }

  @Override
  public List<Vorwert> vorwerte(long zeitreihe, Instant vor, int anzahl) {
    return staende.stream()
        .filter(stand -> stand.zeitreihe() == zeitreihe && !stand.storniert()[0])
        .filter(stand -> stand.stand().zeitpunkt().isBefore(vor))
        .sorted(Comparator.comparing((Stand stand) -> stand.stand().zeitpunkt()).reversed())
        .limit(anzahl)
        .map(stand -> new Vorwert(stand.lieferung(), stand.stand()))
        .toList();
  }

  @Override
  public boolean energiemengeAnlegen(Zeitreihe zeitreihe, long lieferung, Energiemenge menge) {
    if (gueltigeMenge(zeitreihe.id(), new Zeitraum(menge.beginn(), menge.ende())).isPresent()) {
      return false;
    }
    mengen.add(new Menge(zeitreihe.id(), lieferung, menge, new boolean[1]));
    return true;
  }

  @Override
  public Optional<Bestandsmenge> gueltigeMenge(long zeitreihe, Zeitraum zeitraum) {
    return mengen.stream()
        .filter(menge -> menge.zeitreihe() == zeitreihe && !menge.storniert()[0])
        .filter(menge ->
            menge.menge().beginn().equals(zeitraum.beginn())
                && menge.menge().ende().equals(zeitraum.ende()))
        .findFirst()
        .map(menge -> new Bestandsmenge(menge.lieferung(), menge.menge()));
  }

  @Override
  public void zusatzangabenAnlegen(
      Zeitreihe zeitreihe, long lieferung, List<Zusatzangabe> angaben) {
    zusatzangaben.addAll(angaben);
  }

  @Override
  public void stornieren(long lieferung) {
    staende.stream()
        .filter(stand -> stand.lieferung() == lieferung)
        .forEach(stand -> stand.storniert()[0] = true);
    mengen.stream()
        .filter(menge -> menge.lieferung() == lieferung)
        .forEach(menge -> menge.storniert()[0] = true);
  }

  @Override
  public Optional<Long> eroeffnen(NeuerBefund neu) {
    if (befunde.stream()
        .anyMatch(zeile ->
            zeile.offen
                && zeile.neu.zeitreihe().id() == neu.zeitreihe().id()
                && zeile.neu.befund().regel() == neu.befund().regel()
                && zeile.neu.befund().beginn().equals(neu.befund().beginn()))) {
      return Optional.empty();
    }
    var zeile = new Befundzeile(naechsteId++, neu);
    befunde.add(zeile);
    return Optional.of(zeile.id);
  }

  @Override
  public List<OffenerBefund> offen(long zeitreihe, Set<Plausibilitaetsregel> regeln) {
    return befunde.stream()
        .filter(zeile -> zeile.offen && zeile.neu.zeitreihe().id() == zeitreihe)
        .filter(zeile -> regeln.contains(zeile.neu.befund().regel()))
        .map(zeile -> {
          var befund = zeile.neu.befund();
          return new OffenerBefund(
              zeile.id,
              befund.regel(),
              befund.beginn(),
              befund.ende(),
              befund.anzahl(),
              befund.lieferungen());
        })
        .toList();
  }

  @Override
  public void schliessen(Collection<Long> ids, Instant jetzt) {
    befunde.stream()
        .filter(zeile -> zeile.offen && ids.contains(zeile.id))
        .forEach(zeile -> {
          zeile.offen = false;
          zeile.geschlossenUm = jetzt;
        });
  }

  @Override
  public int anlegen(Zeitreihe zeitreihe, long befund, List<Ersatzwert> neue, Instant jetzt) {
    int angelegt = 0;
    for (var wert : neue) {
      if (ersatzwerte.putIfAbsent(zeitreihe.id() + "@" + wert.beginn(), wert) == null) {
        angelegt++;
      }
    }
    return angelegt;
  }

  @Override
  public int anlegen(LocalDate von, LocalDate bis) {
    int angelegt = 0;
    for (var monat = YearMonth.from(von);
        !monat.isAfter(YearMonth.from(bis));
        monat = monat.plusMonths(1)) {
      if (partitionen.add(monat)) {
        angelegt++;
      }
    }
    return angelegt;
  }

  @Override
  public Set<YearMonth> vorhanden() {
    return Set.copyOf(partitionen);
  }

  @Override
  public boolean lueckenlauf(String mandant) {
    return sperreFrei;
  }
}
