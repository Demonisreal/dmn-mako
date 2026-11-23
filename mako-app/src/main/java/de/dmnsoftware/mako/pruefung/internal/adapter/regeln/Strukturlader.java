package de.dmnsoftware.mako.pruefung.internal.adapter.regeln;

import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Elementdefinition;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Elementformat;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Gruppendefinition;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Migstatus;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Migstruktur;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentdefinition;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentmuster;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Strukturelement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

final class Strukturlader {

  private static final Pattern COMPOSITE = Pattern.compile("[CS][0-9]{3}");
  private static final Set<String> UMSCHLAG = Set.of("UNB", "UNZ");
  private static final Map<String, String> VORGANG = Map.of("UTILMD", "IDE+24");

  record Segmentinfo(Segmentdefinition definition, Optional<List<String>> qualifier) {}

  record Struktur(Migstruktur migstruktur, Map<String, Segmentinfo> segmente) {}

  private record Variante(
      String nr, String gruppe, Migstatus status, int maxWdh, Optional<String> eltern) {}

  private record Rohsegment(String nr, Optional<String> variante, Segmentinfo info) {}

  private Strukturlader() {}

  static Struktur lade(Yamlknoten datei) {
    var typ = datei.text("typ");
    Map<String, Rohsegment> segmente = new LinkedHashMap<>();
    for (var knoten : datei.liste("segmente")) {
      var segment = segment(knoten);
      if (segmente.put(segment.nr(), segment) != null) {
        throw knoten.fehler("MIG-Nr. " + segment.nr() + " doppelt");
      }
    }
    Map<String, Variante> varianten = new LinkedHashMap<>();
    for (var gruppe : datei.liste("gruppen")) {
      var name = gruppe.text("id");
      for (var knoten : gruppe.liste("varianten")) {
        var nr = knoten.text("nr");
        if (!segmente.containsKey(nr)) {
          throw knoten.fehler("Auslöser " + nr + " steht nicht unter segmente");
        }
        varianten.put(
            nr,
            new Variante(
                nr,
                name,
                status(knoten),
                knoten.zahl("maxwdh"),
                knoten.textOder("eltern_variante")));
      }
    }
    var inhalt = inhalt(Optional.empty(), segmente, varianten);
    Map<String, Segmentinfo> infos = new HashMap<>();
    segmente.forEach((nr, segment) -> infos.put(nr, segment.info()));
    var vorgang =
        Optional.ofNullable(VORGANG.get(typ))
            .map(kennung ->
                varianten.keySet().stream()
                    .filter(nr -> segmente.get(nr).info().definition().passt(beispiel(kennung)))
                    .findFirst()
                    .orElseThrow(() -> datei.fehler("keine Gruppe mit Auslöser " + kennung)));
    return new Struktur(new Migstruktur(typ, vorgang, inhalt), infos);
  }

  private static List<Strukturelement> inhalt(
      Optional<String> eltern, Map<String, Rohsegment> segmente, Map<String, Variante> varianten) {
    List<String> nummern = new ArrayList<>();
    segmente.values().stream()
        .filter(segment -> segment.variante().equals(eltern))
        .filter(segment -> !varianten.containsKey(segment.nr()))
        .filter(segment -> !UMSCHLAG.contains(segment.info().definition().tag()))
        .forEach(segment -> nummern.add(segment.nr()));
    varianten.values().stream()
        .filter(variante -> variante.eltern().equals(eltern))
        .forEach(variante -> nummern.add(variante.nr()));
    nummern.sort(Comparator.naturalOrder());
    List<Strukturelement> inhalt = new ArrayList<>();
    eltern.ifPresent(nr -> inhalt.add(segmente.get(nr).info().definition()));
    for (var nr : nummern) {
      var variante = varianten.get(nr);
      if (variante == null) {
        inhalt.add(segmente.get(nr).info().definition());
      } else {
        inhalt.add(
            new Gruppendefinition(
                variante.gruppe(),
                variante.status(),
                variante.maxWdh(),
                inhalt(Optional.of(nr), segmente, varianten)));
      }
    }
    return inhalt;
  }

  private static Rohsegment segment(Yamlknoten knoten) {
    var nr = knoten.text("nr");
    var tag = knoten.text("tag");
    var qualifier = qualifier(knoten.kind("qualifier"));
    List<Elementdefinition> elemente = new ArrayList<>();
    Map<Integer, Migstatus> composites = new HashMap<>();
    Optional<Elementdefinition> kennzeichnend = Optional.empty();
    for (var element : knoten.liste("elemente")) {
      var id = element.text("id");
      var pos = element.liste("pos");
      if (pos.size() != 2) {
        throw element.fehler("pos braucht [element, komponente]");
      }
      int stelle = pos.get(0).zahl();
      int komponente = pos.get(1).zahl();
      if (stelle < 1 || komponente < 0) {
        throw element.fehler("pos außerhalb des Segments");
      }
      var status = status(element);
      if (COMPOSITE.matcher(id).matches()) {
        composites.put(stelle, status);
        continue;
      }
      var wirksam = status;
      var composite = composites.get(stelle);
      if (komponente > 0 && composite != null && !composite.pflicht()) {
        wirksam = composite;
      }
      Optional<Elementformat> format = Optional.empty();
      if (status != Migstatus.N || element.hat("format")) {
        try {
          format = Optional.of(Elementformat.aus(element.text("format")));
        } catch (IllegalArgumentException e) {
          throw element.fehler(e.getMessage(), e);
        }
      }
      var definition =
          new Elementdefinition(
              id,
              stelle - 1,
              Math.max(komponente - 1, 0),
              wirksam,
              format,
              Set.copyOf(element.texte("werte")));
      elemente.add(definition);
      if (kennzeichnend.isEmpty() && !definition.wertevorrat().isEmpty()) {
        kennzeichnend = Optional.of(definition);
      }
    }
    var kennung =
        qualifier.isPresent()
            ? Segmentmuster.aus(tag + "+" + String.join("/", qualifier.get()))
            : kennzeichnend.map(element -> muster(tag, element)).orElse(Segmentmuster.aus(tag));
    var definition =
        new Segmentdefinition(nr, kennung, status(knoten), knoten.zahl("maxwdh"), elemente);
    return new Rohsegment(
        nr, knoten.textOder("gruppen_variante"), new Segmentinfo(definition, qualifier));
  }

  private static Optional<List<String>> qualifier(Yamlknoten knoten) {
    if (!knoten.vorhanden()) {
      return Optional.empty();
    }
    if (knoten.knoten().isArray()) {
      return Optional.of(
          IntStream.range(0, knoten.knoten().size())
              .mapToObj(i -> knoten.knoten().get(i).asString())
              .toList());
    }
    return Optional.of(List.of(knoten.text()));
  }

  private static Segmentmuster muster(String tag, Elementdefinition element) {
    var text = new StringBuilder(tag);
    text.append("+".repeat(element.element() + 1));
    text.append(":".repeat(element.komponente()));
    text.append(String.join("/", element.wertevorrat().stream().sorted().toList()));
    return Segmentmuster.aus(text.toString());
  }

  private static Segment beispiel(String kennung) {
    var teile = kennung.split("\\+");
    return new Segment(teile[0], Datenelement.of(teile[1]));
  }

  private static Migstatus status(Yamlknoten knoten) {
    var text = knoten.text("status");
    try {
      return Migstatus.valueOf(text);
    } catch (IllegalArgumentException e) {
      throw knoten.kind("status").fehler("unbekannter MIG-Status " + text, e);
    }
  }
}
