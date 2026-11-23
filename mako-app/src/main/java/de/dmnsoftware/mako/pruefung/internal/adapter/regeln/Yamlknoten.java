package de.dmnsoftware.mako.pruefung.internal.adapter.regeln;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import tools.jackson.databind.JsonNode;

record Yamlknoten(JsonNode knoten, String datei, String pfad) {

  Regelfehler fehler(String meldung) {
    return new Regelfehler(datei + (pfad.isEmpty() ? "" : ": " + pfad) + ": " + meldung);
  }

  Regelfehler fehler(String meldung, Throwable ursache) {
    return new Regelfehler(datei + (pfad.isEmpty() ? "" : ": " + pfad) + ": " + meldung, ursache);
  }

  boolean vorhanden() {
    return knoten != null && !knoten.isMissingNode() && !knoten.isNull();
  }

  boolean hat(String name) {
    return kind(name).vorhanden();
  }

  Yamlknoten kind(String name) {
    return new Yamlknoten(
        knoten == null ? null : knoten.path(name),
        datei,
        pfad.isEmpty() ? name : pfad + "." + name);
  }

  Yamlknoten pflicht(String name) {
    var kind = kind(name);
    if (!kind.vorhanden()) {
      throw kind.fehler("Pflichtfeld fehlt");
    }
    return kind;
  }

  String text() {
    if (!vorhanden() || !(knoten.isString() || knoten.isNumber() || knoten.isBoolean())) {
      throw fehler("erwartet einen Text");
    }
    return knoten.asString();
  }

  String text(String name) {
    return pflicht(name).text();
  }

  Optional<String> textOder(String name) {
    var kind = kind(name);
    return kind.vorhanden() ? Optional.of(kind.text()) : Optional.empty();
  }

  int zahl() {
    if (!vorhanden() || !knoten.isInt()) {
      throw fehler("erwartet eine ganze Zahl");
    }
    return knoten.intValue();
  }

  int zahl(String name) {
    return pflicht(name).zahl();
  }

  boolean wahr(String name) {
    var kind = kind(name);
    if (!kind.vorhanden()) {
      return false;
    }
    if (!kind.knoten.isBoolean()) {
      throw kind.fehler("erwartet true oder false");
    }
    return kind.knoten.booleanValue();
  }

  List<Yamlknoten> liste(String name) {
    var kind = kind(name);
    if (!kind.vorhanden()) {
      return List.of();
    }
    if (!kind.knoten.isArray()) {
      throw kind.fehler("erwartet eine Liste");
    }
    return IntStream.range(0, kind.knoten.size())
        .mapToObj(i -> new Yamlknoten(kind.knoten.get(i), datei, kind.pfad + "[" + i + "]"))
        .toList();
  }

  List<String> texte(String name) {
    return liste(name).stream().map(Yamlknoten::text).toList();
  }

  List<Map.Entry<String, Yamlknoten>> eintraege() {
    if (!vorhanden() || !knoten.isObject()) {
      throw fehler("erwartet eine Zuordnung");
    }
    List<Map.Entry<String, Yamlknoten>> eintraege = new ArrayList<>();
    for (var name : knoten.propertyNames()) {
      eintraege.add(Map.entry(name, kind(name)));
    }
    return eintraege;
  }

  String einzigerSchluessel() {
    var eintraege = eintraege();
    if (eintraege.size() != 1) {
      throw fehler("erwartet genau einen Schlüssel, gefunden " + eintraege.size());
    }
    return eintraege.getFirst().getKey();
  }
}
