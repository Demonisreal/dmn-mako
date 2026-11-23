package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.syntax.GelesenesSegment;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Pruefschablone;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Gruppeninstanz;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentvorkommen;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Strukturbefund;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Strukturfehler;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Strukturleser;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversion;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Nachrichtenregeln;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

public final class Syntaxpruefer {

  private final Formatversion version;

  public Syntaxpruefer(Formatversion version) {
    this.version = version;
  }

  public Syntaxergebnis pruefe(Nachrichtenrohling rohling) {
    var typ = rohling.kopf().kennung().typ();
    var regeln =
        version
            .regeln(typ)
            .orElseThrow(() -> new IllegalArgumentException("Keine Struktur für " + typ));
    var baum = new Strukturleser(regeln.struktur(), bevorzugt(rohling, typ, regeln)).lies(rohling);
    List<Strukturbefund> befunde = new ArrayList<>(baum.befunde());
    List<Geschaeftsvorfall> vorfaelle = new ArrayList<>();
    if (regeln.schablonen().isEmpty()) {
      return new Syntaxergebnis(baum, befunde, vorfaelle);
    }
    var vorgang = regeln.struktur().vorgang();
    List<Gruppeninstanz> instanzen =
        vorgang.isPresent()
            ? baum.wurzel()
                .mitNachfahren()
                .filter(instanz -> instanz.definition().ausloeser().nr().equals(vorgang.get()))
                .toList()
            : List.of(baum.wurzel());
    if (instanzen.isEmpty()) {
      befunde.add(
          new Strukturbefund(
              Strukturfehler.SEGMENT_FEHLT,
              rohling.segmente().size() + 1,
              regeln.struktur().element(vorgang.orElseThrow()).orElseThrow().ausloeser().tag(),
              0,
              0));
    }
    int position = 1;
    for (var instanz : instanzen) {
      var pid = pidsegment(instanz);
      var vorgangsnummer =
          vorgang
              .map(_ -> instanz.ausloeser().segment().komponente(1, 0))
              .filter(nummer -> !nummer.isEmpty());
      if (pid.isEmpty()) {
        befunde.add(
            new Strukturbefund(
                Strukturfehler.SEGMENT_FEHLT, instanz.ausloeser().position(), "RFF", 0, 0));
      } else if (!gueltig(typ, pid.get().segment().komponente(0, 1))) {
        var befund =
            new Strukturbefund(
                Strukturfehler.WERT_NICHT_ERLAUBT, pid.get().position(), "RFF", 2, 2);
        if (!befunde.contains(befund)) {
          befunde.add(befund);
        }
      }
      vorfaelle.add(
          new Geschaeftsvorfall(
              position++,
              vorgangsnummer,
              pid.map(segment -> segment.segment().komponente(0, 1)),
              instanz));
    }
    return new Syntaxergebnis(
        baum,
        befunde.subList(0, Math.min(befunde.size(), Strukturleser.HOECHSTENS_BEFUNDE)),
        vorfaelle);
  }

  private boolean gueltig(String typ, String text) {
    try {
      return version.pruefidentifikatoren().angabe(typ, Pruefidentifikator.aus(text)).isPresent();
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  private static Optional<Segmentvorkommen> pidsegment(Gruppeninstanz instanz) {
    return instanz
        .alleSegmente()
        .filter(segment -> segment.segment().tag().equals("RFF"))
        .filter(segment -> segment.segment().qualifier().equals("Z13"))
        .findFirst();
  }

  private Set<String> bevorzugt(Nachrichtenrohling rohling, String typ, Nachrichtenregeln regeln) {
    Set<String> nummern = new HashSet<>();
    Stream.concat(Stream.of(rohling.unh()), rohling.segmente().stream())
        .map(GelesenesSegment::segment)
        .filter(segment -> segment.tag().equals("RFF") && segment.qualifier().equals("Z13"))
        .map(segment -> segment.komponente(0, 1))
        .filter(text -> gueltig(typ, text))
        .map(Pruefidentifikator::aus)
        .flatMap(pid -> regeln.schablone(pid).stream())
        .forEach(schablone -> nummern.addAll(nummern(schablone)));
    return nummern;
  }

  private static Set<String> nummern(Pruefschablone schablone) {
    Set<String> nummern = new HashSet<>();
    schablone.gruppen().forEach(gruppe -> nummern.add(gruppe.oeffnet()));
    schablone.segmente().forEach(segment -> nummern.add(segment.nr()));
    return nummern;
  }
}
