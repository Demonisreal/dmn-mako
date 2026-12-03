package de.dmnsoftware.mako.wechsel;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.kalender.Werktagskalender;
import de.dmnsoftware.simulator.messstellenbetreiber.Messstellenbetreiber;
import de.dmnsoftware.simulator.netzbetreiber.Altlieferant;
import de.dmnsoftware.simulator.netzbetreiber.Marktlokation;
import de.dmnsoftware.simulator.netzbetreiber.Netzbetreiber;
import de.dmnsoftware.simulator.netzbetreiber.Netzgebiet;
import de.dmnsoftware.simulator.netzbetreiber.Zuordnung;
import de.dmnsoftware.simulator.postfach.DateisystemPostfach;
import de.dmnsoftware.simulator.postfach.Postfach;
import de.dmnsoftware.simulator.postfach.Postfach.Datei;
import de.dmnsoftware.simulator.schale.Schale;
import de.dmnsoftware.simulator.verhalten.Altlieferantmodus;
import de.dmnsoftware.simulator.verhalten.Antwortmodus;
import de.dmnsoftware.simulator.verhalten.Aperakmodus;
import de.dmnsoftware.simulator.verhalten.Verhalten;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

public final class Marktsimulator {

  private final Schale schale;
  private final Postfach postfach;
  private final Verhalten verhalten;
  private final String fremdlieferant;
  private final VerstellbareUhr uhr;

  public record Netzlokation(
      MaloId malo, MeloId melo, Optional<MarktpartnerId> lieferant, LocalDate seit) {}

  Marktsimulator(
      Path kanal,
      String wir,
      String netzbetreiber,
      String fremdlieferant,
      List<Netzlokation> lokationen,
      Werktagskalender kalender,
      VerstellbareUhr uhr) {
    this.postfach = new DateisystemPostfach(kanal, 32L * 1024 * 1024);
    this.verhalten =
        new Verhalten(Aperakmodus.NORMAL, new Antwortmodus.Normal(), Altlieferantmodus.ZUSTIMMEN);
    this.fremdlieferant = fremdlieferant;
    this.uhr = uhr;
    var gebiet =
        new Netzgebiet(
            netzbetreiber,
            lokationen.stream()
                .map(lokation ->
                    new Marktlokation(
                        lokation.malo().id(),
                        lokation
                            .lieferant()
                            .map(lieferant -> new Zuordnung(lieferant.id(), lokation.seit())),
                        true))
                .toList(),
            Set.of());
    var messlokationen =
        lokationen.stream()
            .collect(
                Collectors.toMap(
                    lokation -> lokation.malo().id(), lokation -> lokation.melo().id()));
    var nummern = new AtomicInteger();
    this.schale =
        new Schale(
            new Netzbetreiber(gebiet, kalender, verhalten, () -> "NB" + nummern.incrementAndGet()),
            new Altlieferant(verhalten),
            new Messstellenbetreiber(netzbetreiber, messlokationen),
            verhalten,
            netzbetreiber,
            Set.of(wir),
            uhr);
  }

  public Verhalten verhalten() {
    return verhalten;
  }

  public List<Datei> fremdanmeldung(MaloId malo, LocalDate beginn) {
    return ablegen(schale.fremdanmeldung(malo.id(), beginn, fremdlieferant, uhr.instant()));
  }

  public List<Datei> takt() {
    var jetzt = uhr.instant();
    var dateien = new ArrayList<Datei>();
    for (var datei : postfach.abholen(Integer.MAX_VALUE)) {
      dateien.addAll(schale.verarbeite(datei, jetzt));
    }
    dateien.addAll(schale.tick(jetzt));
    return ablegen(dateien);
  }

  public static List<String> arten(List<Datei> dateien) {
    return dateien.stream()
        .map(datei -> datei.name().substring(0, datei.name().indexOf('_')))
        .toList();
  }

  private List<Datei> ablegen(List<Datei> dateien) {
    dateien.forEach(datei -> postfach.ablegen(datei.name(), datei.inhalt()));
    return dateien;
  }
}
