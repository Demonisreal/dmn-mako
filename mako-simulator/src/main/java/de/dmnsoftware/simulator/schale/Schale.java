package de.dmnsoftware.simulator.schale;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.syntax.EdifactLesefehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.testdaten.Partnernachrichten.Anlass;
import de.dmnsoftware.edifact.testdaten.Partnernachrichten.Messung;
import de.dmnsoftware.simulator.messstellenbetreiber.Messstellenbetreiber;
import de.dmnsoftware.simulator.netzbetreiber.Altlieferant;
import de.dmnsoftware.simulator.netzbetreiber.Anmeldung;
import de.dmnsoftware.simulator.netzbetreiber.Antwort;
import de.dmnsoftware.simulator.netzbetreiber.Beendigungsantwort;
import de.dmnsoftware.simulator.netzbetreiber.Netzbetreiber;
import de.dmnsoftware.simulator.postfach.Postfach.Datei;
import de.dmnsoftware.simulator.verhalten.Aperakmodus;
import de.dmnsoftware.simulator.verhalten.Verhalten;
import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Schale {

  private static final Logger log = LoggerFactory.getLogger(Schale.class);
  private static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");

  private final Netzbetreiber netzbetreiber;
  private final Altlieferant altlieferant;
  private final Messstellenbetreiber messstellenbetreiber;
  private final Verhalten verhalten;
  private final String netzbetreiberId;
  private final Set<String> erreichbar;
  private final Antwortbau bau;
  private final Map<String, Anmeldekontext> kontexte = new HashMap<>();
  private final AtomicLong fremdanmeldungen = new AtomicLong();

  public Schale(
      Netzbetreiber netzbetreiber,
      Altlieferant altlieferant,
      Messstellenbetreiber messstellenbetreiber,
      Verhalten verhalten,
      String netzbetreiberId,
      Set<String> erreichbar,
      Clock uhr) {
    this.netzbetreiber = netzbetreiber;
    this.altlieferant = altlieferant;
    this.messstellenbetreiber = messstellenbetreiber;
    this.verhalten = verhalten;
    this.netzbetreiberId = netzbetreiberId;
    this.erreichbar = Set.copyOf(erreichbar);
    this.bau = new Antwortbau(uhr);
  }

  public synchronized List<Datei> verarbeite(Datei datei, Instant jetzt) {
    var antworten = new ArrayList<Antwort>();
    var dateien = new ArrayList<Datei>();
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(datei.inhalt()))) {
      var kopf = leser.kopf();
      var sammler = new Nachrichtensammler(leser);
      var nachrichtenleser = new Nachrichtenleser();
      while (sammler.hasNext()) {
        var rohling = sammler.next();
        if (nachrichtenleser.lesen(rohling) instanceof Utilmd utilmd) {
          for (var vorgang : utilmd.vorgaenge()) {
            var kontext = kontext(kopf, rohling.kopf().referenz(), utilmd, vorgang);
            antworten.addAll(vorgang(utilmd, vorgang, kontext, jetzt, dateien));
          }
        }
      }
    } catch (EdifactSyntaxFehler | EdifactLesefehler | IllegalArgumentException e) {
      log.warn("Datei {} ist nicht lesbar: {}", datei.name(), e.getMessage());
      return List.of();
    }
    dateien.addAll(weiterleiten(antworten, jetzt));
    return dateien;
  }

  public synchronized List<Datei> tick(Instant jetzt) {
    return weiterleiten(netzbetreiber.tick(jetzt), jetzt);
  }

  public synchronized List<Datei> fremdanmeldung(
      String malo, LocalDate beginn, String fremderLieferant, Instant jetzt) {
    var vorgangsnummer = "FREMD" + fremdanmeldungen.incrementAndGet();
    kontexte.put(
        vorgangsnummer,
        new Anmeldekontext(
            "", jetzt, "", "", vorgangsnummer, Anlass.WECHSEL, Optional.empty(), Optional.empty()));
    return weiterleiten(
        netzbetreiber.verarbeite(
            new Anmeldung(vorgangsnummer, malo, beginn, fremderLieferant, jetzt)),
        jetzt);
  }

  private List<Antwort> vorgang(
      Utilmd utilmd,
      Utilmd.Vorgang vorgang,
      Anmeldekontext kontext,
      Instant jetzt,
      List<Datei> dateien) {
    return switch (vorgang.pruefidentifikator().alsText()) {
      case "55001" -> anmeldung(utilmd, vorgang, kontext, jetzt);
      case "55011", "55012" -> {
        if (verhalten.aperak() == Aperakmodus.NORMAL) {
          dateien.add(bau.aperak(Antwortbau.partner(netzbetreiberId), utilmd.absender(), kontext));
        }
        yield beendigungsantwort(vorgang, jetzt).map(netzbetreiber::verarbeite).orElse(List.of());
      }
      default -> {
        log.info("Prüfidentifikator {} wird nicht beantwortet", vorgang.pruefidentifikator());
        yield List.of();
      }
    };
  }

  private List<Antwort> anmeldung(
      Utilmd utilmd, Utilmd.Vorgang vorgang, Anmeldekontext kontext, Instant jetzt) {
    if (vorgang.marktlokationen().isEmpty() || vorgang.beginn().isEmpty()) {
      log.warn("Anmeldung {} ohne Marktlokation oder Beginn", vorgang.vorgangsnummer());
      return List.of();
    }
    var malo = vorgang.marktlokationen().getFirst().id();
    vorgang.messlokationen().stream()
        .findFirst()
        .ifPresent(melo -> messstellenbetreiber.merken(malo, melo.id()));
    kontexte.put(vorgang.vorgangsnummer(), kontext);
    return netzbetreiber.verarbeite(
        new Anmeldung(
            vorgang.vorgangsnummer(),
            malo,
            LocalDate.ofInstant(vorgang.beginn().get(), DEUTSCHE_ZEIT),
            utilmd.absender().id(),
            jetzt));
  }

  private static Optional<Beendigungsantwort> beendigungsantwort(
      Utilmd.Vorgang vorgang, Instant jetzt) {
    if (vorgang.bezugsvorgang().isEmpty()) {
      return Optional.empty();
    }
    var anfrage = vorgang.bezugsvorgang().get();
    var code = vorgang.antworten().stream().map(Utilmd.Antwortstatus::code).findFirst().orElse("");
    return Optional.of(
        vorgang.pruefidentifikator().alsText().equals("55011")
            ? new Beendigungsantwort.Zustimmung(anfrage, code, jetzt)
            : new Beendigungsantwort.Widerspruch(anfrage, code, jetzt));
  }

  private List<Datei> weiterleiten(List<Antwort> antworten, Instant jetzt) {
    var offen = new ArrayDeque<>(antworten);
    var alle = new ArrayList<Antwort>();
    while (!offen.isEmpty()) {
      var antwort = offen.poll();
      alle.add(antwort);
      if (antwort instanceof Antwort.Beendigungsanfrage anfrage
          && !erreichbar.contains(anfrage.altlieferant())) {
        altlieferant
            .beantworte(anfrage, jetzt)
            .ifPresent(beendigung -> offen.addAll(netzbetreiber.verarbeite(beendigung)));
      }
    }
    var dateien = new ArrayList<Datei>();
    for (var antwort : alle) {
      if (erreichbar.contains(antwort.empfaenger())) {
        bau.datei(
                netzbetreiberId,
                antwort,
                vorgangsnummer -> Optional.ofNullable(kontexte.get(vorgangsnummer)),
                malo ->
                    messstellenbetreiber
                        .melo(malo)
                        .map(melo ->
                            new Messung(
                                new MeloId(melo), Antwortbau.partner(messstellenbetreiber.id()))))
            .ifPresent(dateien::add);
      }
    }
    messstellenbetreiber.vormerken(alle);
    for (var meldung : messstellenbetreiber.faellige(jetzt)) {
      if (erreichbar.contains(meldung.lieferant())) {
        dateien.add(bau.zaehlerstand(messstellenbetreiber.id(), meldung));
      }
    }
    return dateien;
  }

  private static Anmeldekontext kontext(
      Interchangekopf kopf, String nachrichtenreferenz, Utilmd utilmd, Utilmd.Vorgang vorgang) {
    var anlass =
        vorgang
            .transaktionsgrund()
            .filter(grund -> grund.grund().equals(Anlass.EINZUG.code()))
            .map(grund -> Anlass.EINZUG)
            .orElse(Anlass.WECHSEL);
    var kunde =
        vorgang.beteiligte().stream()
            .filter(Utilmd.Beteiligter.Kunde.class::isInstance)
            .map(Utilmd.Beteiligter.Kunde.class::cast)
            .filter(beteiligter -> beteiligter.rolle().equals("Z09"))
            .map(Utilmd.Beteiligter.Kunde::name)
            .findFirst();
    var produkt =
        vorgang.sequenzen().stream()
            .flatMap(sequenz -> sequenz.produkt().stream())
            .map(Utilmd.Produkt::code)
            .findFirst();
    return new Anmeldekontext(
        kopf.referenz(),
        kopf.erstellt(),
        nachrichtenreferenz,
        utilmd.dokumentennummer(),
        vorgang.vorgangsnummer(),
        anlass,
        kunde,
        produkt);
  }
}
