package de.dmnsoftware.mako.pruefung.internal.adapter.regeln;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Ausdrucksfehler;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Normalform;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Normalisierer;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Coderegel;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Elementregel;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Gruppenregel;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Operand;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Operandangabe;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Pruefschablone;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Segmentregel;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Status;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Statusangabe;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

final class Schablonenlader {

  private final Strukturlader.Struktur struktur;
  private final Normalisierer normalisierer;
  private final Nachrichtenkennung kennung;

  Schablonenlader(
      Strukturlader.Struktur struktur, Normalisierer normalisierer, Nachrichtenkennung kennung) {
    this.struktur = struktur;
    this.normalisierer = normalisierer;
    this.kennung = kennung;
  }

  Pruefschablone lade(Yamlknoten datei) {
    var typ = datei.text("nachricht");
    if (!typ.equals(kennung.typ())) {
      throw datei.kind("nachricht").fehler("passt nicht zum Verzeichnis " + kennung.typ());
    }
    Pruefidentifikator pid;
    try {
      pid = Pruefidentifikator.aus(datei.text("pid"));
    } catch (IllegalArgumentException e) {
      throw datei.kind("pid").fehler(e.getMessage(), e);
    }
    List<Gruppenregel> gruppen = new ArrayList<>();
    for (var gruppe : datei.liste("gruppen")) {
      var oeffnet = gruppe.text("oeffnet");
      pruefeSegment(gruppe.kind("oeffnet"), oeffnet);
      gruppen.add(
          new Gruppenregel(
              gruppe.text("sg"), oeffnet, gruppe.text("name"), status(gruppe), gruppe.text("q")));
    }
    List<Segmentregel> segmente = new ArrayList<>();
    for (var eintrag : datei.liste("segmente")) {
      var segment = eintrag.pflicht("segment");
      var nr = segment.text("nr");
      var info = pruefeSegment(segment.kind("nr"), nr);
      pruefeKennung(segment, info);
      List<Elementregel> elemente = new ArrayList<>();
      for (var element : eintrag.liste("elemente")) {
        elemente.add(element(element, info));
      }
      var regel =
          new Segmentregel(
              nr,
              segment.text("kennung"),
              segment.text("name"),
              status(segment),
              elemente,
              segment.text("q"));
      if (regel.kennung().equals("UNH")) {
        pruefeNachrichtenkennung(eintrag, regel);
      }
      segmente.add(regel);
    }
    var schablone = new Pruefschablone(typ, pid, datei.text("name"), gruppen, segmente);
    if (datei.hat("zeilenzahl") && schablone.zeilen() != datei.zahl("zeilenzahl")) {
      throw datei
          .kind("zeilenzahl")
          .fehler(datei.zahl("zeilenzahl") + " angegeben, " + schablone.zeilen() + " gelesen");
    }
    return schablone;
  }

  private Strukturlader.Segmentinfo pruefeSegment(Yamlknoten knoten, String nr) {
    var info = struktur.segmente().get(nr);
    if (info == null) {
      throw knoten.fehler("Segment " + nr + " steht nicht in struktur.yaml");
    }
    return info;
  }

  private void pruefeKennung(Yamlknoten segment, Strukturlader.Segmentinfo info) {
    var kennung = segment.text("kennung");
    var teile = kennung.split("\\+", -1);
    if (!teile[0].equals(info.definition().tag()) || !segment.text("tag").equals(teile[0])) {
      throw segment
          .kind("kennung")
          .fehler(kennung + " passt nicht zum Tag " + info.definition().tag());
    }
    if (teile.length > 1 && info.qualifier().isPresent()) {
      for (var qualifier : teile[1].split(":")[0].split("/")) {
        if (!info.qualifier().get().contains(qualifier)) {
          throw segment
              .kind("kennung")
              .fehler(
                  "Qualifier "
                      + qualifier
                      + " steht nicht in der MIG zu "
                      + info.definition().nr());
        }
      }
    }
  }

  private Elementregel element(Yamlknoten element, Strukturlader.Segmentinfo info) {
    var de = element.text("de");
    var vorkommen = element.hat("occ") ? element.zahl("occ") : 1;
    var definitionen =
        info.definition().elemente().stream()
            .filter(definition -> definition.de().equals(de))
            .toList();
    if (definitionen.size() < vorkommen) {
      throw element
          .kind("de")
          .fehler(
              "DE"
                  + de
                  + " (Vorkommen "
                  + vorkommen
                  + ") steht nicht im Segment "
                  + info.definition().nr());
    }
    Set<String> wertevorrat =
        definitionen.stream()
            .flatMap(definition -> definition.wertevorrat().stream())
            .collect(Collectors.toSet());
    List<Operandangabe> operanden = new ArrayList<>();
    if (element.hat("op")) {
      operanden.add(operand(element, element.kind("op"), element.kind("wenn")));
    }
    for (var angabe : element.liste("ops")) {
      operanden.add(operand(angabe, angabe.pflicht("op"), angabe.kind("wenn")));
    }
    List<Coderegel> codes = new ArrayList<>();
    for (var code : element.liste("codes")) {
      var wert = code.text("c");
      if (!wertevorrat.contains(wert)) {
        throw code.kind("c")
            .fehler(
                "Code "
                    + wert
                    + " steht nicht im Wertevorrat von DE"
                    + de
                    + " in "
                    + info.definition().nr());
      }
      codes.add(
          new Coderegel(
              wert,
              operand(code, code.pflicht("op"), code.kind("wenn")),
              code.textOder("q").orElseGet(() -> element.text("q"))));
    }
    if (operanden.isEmpty() && codes.isEmpty()) {
      throw element.fehler("weder op noch codes");
    }
    return new Elementregel(
        de, vorkommen, element.textOder("name").orElse(""), operanden, codes, element.text("q"));
  }

  private void pruefeNachrichtenkennung(Yamlknoten eintrag, Segmentregel unh) {
    var erwartet =
        Map.of(
            "0065", kennung.typ(),
            "0052", kennung.version(),
            "0054", kennung.freigabe(),
            "0051", kennung.organisation(),
            "0057", kennung.anwendungscode());
    for (var element : unh.elemente()) {
      var soll = erwartet.get(element.de());
      if (soll == null) {
        continue;
      }
      var codes = element.codes().stream().map(Coderegel::code).toList();
      if (!codes.equals(List.of(soll))) {
        throw eintrag.fehler(
            "UNH DE" + element.de() + " " + codes + " passt nicht zu formatversion.yaml " + soll);
      }
    }
  }

  private Operandangabe operand(Yamlknoten ort, Yamlknoten op, Yamlknoten wenn) {
    Operand operand;
    try {
      operand = Operand.valueOf(op.text());
    } catch (IllegalArgumentException e) {
      throw op.fehler("unbekannter Operand " + op.text(), e);
    }
    return new Operandangabe(operand, form(wenn), wenn.vorhanden() ? wenn.text() : "");
  }

  private List<Statusangabe> status(Yamlknoten knoten) {
    List<Statusangabe> status = new ArrayList<>();
    for (var angabe : knoten.liste("status")) {
      Status art;
      try {
        art = Status.valueOf(angabe.text("s").toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException e) {
        throw angabe.kind("s").fehler("unbekannter Status " + angabe.text("s"), e);
      }
      var wenn = angabe.kind("wenn");
      status.add(new Statusangabe(art, form(wenn), wenn.vorhanden() ? wenn.text() : ""));
    }
    if (status.isEmpty()) {
      throw knoten.fehler("ohne Status");
    }
    return status;
  }

  private Normalform form(Yamlknoten wenn) {
    if (!wenn.vorhanden()) {
      return Normalform.IMMER;
    }
    try {
      return normalisierer.normalisiere(Bedingungslader.ausdruck(wenn));
    } catch (Ausdrucksfehler e) {
      throw wenn.fehler(e.getMessage(), e);
    }
  }
}
