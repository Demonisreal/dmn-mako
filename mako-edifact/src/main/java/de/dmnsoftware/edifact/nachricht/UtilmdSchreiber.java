package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Segment;
import java.util.ArrayList;
import java.util.List;

final class UtilmdSchreiber {

  List<Segment> schreiben(Utilmd utilmd) {
    var bau =
        new Segmentbau()
            .segment(
                "BGM",
                Datenelement.of(utilmd.kategorie()),
                Datenelement.of(utilmd.dokumentennummer()))
            .dtm("137", utilmd.nachrichtendatum())
            .nad("MS", utilmd.absender())
            .nad("MR", utilmd.empfaenger());
    for (var vorgang : utilmd.vorgaenge()) {
      vorgang(bau, vorgang);
    }
    return bau.segmente();
  }

  private static void vorgang(Segmentbau bau, Utilmd.Vorgang vorgang) {
    bau.segment("IDE", Datenelement.of("24"), Datenelement.of(vorgang.vorgangsnummer()));
    vorgang.beginn().ifPresent(beginn -> bau.dtm("92", beginn));
    vorgang.ende().ifPresent(ende -> bau.dtm("93", ende));
    vorgang.uebertragungstagAnmeldung().ifPresent(tag -> bau.dtm("154", tag));
    vorgang.lieferbeginnInBearbeitung().ifPresent(beginn -> bau.dtm("Z07", beginn));
    vorgang.naechsteBearbeitung().ifPresent(termin -> bau.dtm("Z08", termin));
    vorgang
        .transaktionsgrund()
        .ifPresent(grund ->
            bau.segment(
                "STS",
                Datenelement.of("7"),
                Datenelement.LEER,
                Datenelement.of(grund.grund()),
                Datenelement.of(grund.ergaenzung().orElse(""))));
    for (var antwort : vorgang.antworten()) {
      status(bau, "E01", antwort);
    }
    vorgang.antwortDesDritten().ifPresent(antwort -> status(bau, "Z35", antwort));
    for (var malo : vorgang.marktlokationen()) {
      bau.segment("LOC", Datenelement.of("Z16"), Datenelement.of(malo.id()));
    }
    for (var melo : vorgang.messlokationen()) {
      bau.segment("LOC", Datenelement.of("Z17"), Datenelement.of(melo.id()));
    }
    bau.rff("Z13", vorgang.pruefidentifikator().alsText());
    vorgang.bezugsvorgang().ifPresent(bezug -> bau.rff("TN", bezug));
    for (var sequenz : vorgang.sequenzen()) {
      sequenz(bau, sequenz);
    }
    for (var beteiligter : vorgang.beteiligte()) {
      switch (beteiligter) {
        case Utilmd.Beteiligter.Marktpartner(var rolle, var id) -> bau.nad(rolle, id);
        case Utilmd.Beteiligter.Kunde kunde -> kunde(bau, kunde);
      }
    }
  }

  private static void status(Segmentbau bau, String kategorie, Utilmd.Antwortstatus antwort) {
    bau.segment(
        "STS",
        Datenelement.of(kategorie),
        Datenelement.LEER,
        Datenelement.of(antwort.code(), antwort.codeliste()));
  }

  private static void sequenz(Segmentbau bau, Utilmd.Sequenz sequenz) {
    bau.segment(
        "SEQ",
        Datenelement.of(sequenz.handlung()),
        Datenelement.of(sequenz.folgenummer().orElse("")));
    sequenz
        .produkt()
        .ifPresent(produkt ->
            bau.segment(
                "PIA", Datenelement.of("5"), Datenelement.of(produkt.code(), produkt.art())));
    for (var merkmal : sequenz.merkmale()) {
      bau.segment(
          "CCI",
          Datenelement.of(merkmal.klasse().orElse("")),
          Datenelement.LEER,
          Datenelement.of(merkmal.merkmal().orElse("")),
          Datenelement.of(merkmal.auspraegung().orElse("")));
      for (var wert : merkmal.werte()) {
        bau.segment(
            "CAV",
            Datenelement.of(wert.code(), wert.codeliste().orElse(""), "", wert.wert().orElse("")));
      }
    }
  }

  private static void kunde(Segmentbau bau, Utilmd.Beteiligter.Kunde kunde) {
    var name = new ArrayList<>(kunde.name().teile());
    while (name.size() < 5) {
      name.add("");
    }
    name.add(kunde.name().struktur());
    var elemente = new ArrayList<Datenelement>();
    elemente.add(Datenelement.of(kunde.rolle()));
    elemente.add(Datenelement.LEER);
    elemente.add(Datenelement.LEER);
    elemente.add(new Datenelement(name));
    kunde
        .anschrift()
        .ifPresent(anschrift -> {
          elemente.add(new Datenelement(anschrift.strasse()));
          elemente.add(Datenelement.of(anschrift.ort()));
          elemente.add(Datenelement.LEER);
          elemente.add(Datenelement.of(anschrift.postleitzahl().orElse("")));
          elemente.add(Datenelement.of(anschrift.land()));
        });
    bau.segment("NAD", elemente.toArray(Datenelement[]::new));
  }
}
