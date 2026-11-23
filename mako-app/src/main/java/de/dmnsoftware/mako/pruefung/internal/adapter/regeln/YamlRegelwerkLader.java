package de.dmnsoftware.mako.pruefung.internal.adapter.regeln;

import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Antwortregeln;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.ErcZuordnung;
import de.dmnsoftware.mako.pruefung.internal.domain.antwort.Toleranzfenster;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Bedingung;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.BedingungsId;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Bedingungsausdruck;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Bedingungskatalog;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Normalisierer;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Verstossart;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Wirkung;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Pruefschablone;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentdefinition;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversion;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Nachrichtenregeln;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Pidangabe;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Pruefidentifikatoren;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Regelstand;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Regelwerk;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.MonthDay;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.api.lowlevel.Parse;
import org.snakeyaml.engine.v2.events.Event;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.dataformat.yaml.YAMLFactory;
import tools.jackson.dataformat.yaml.YAMLMapper;

public final class YamlRegelwerkLader {

  static final int HOECHSTENS_BYTES = 2 * 1024 * 1024;

  private static final List<String> MIT_SCHABLONEN = List.of("UTILMD", "MSCONS");
  private static final List<String> NUR_STRUKTUR = List.of("APERAK");
  private static final Pattern TAG_UND_ZEIT =
      Pattern.compile("([0-9]{2})\\.([0-9]{2})\\. ([0-9]{2}):([0-9]{2})");
  private static final Pattern PID_DATEI = Pattern.compile("(UTILMD|MSCONS)/[0-9]{5}\\.yaml");

  private final ResourcePatternResolver resolver;
  private final LoadSettings grenzen;
  private final YAMLMapper mapper;

  public YamlRegelwerkLader(ResourcePatternResolver resolver) {
    this.resolver = resolver;
    this.grenzen =
        LoadSettings.builder()
            .setCodePointLimit(HOECHSTENS_BYTES)
            .setMaxAliasesForCollections(0)
            .setAllowDuplicateKeys(false)
            .build();
    var fabrik = YAMLFactory.builder().loadSettings(grenzen).build();
    this.mapper =
        YAMLMapper.builder(fabrik).enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
  }

  public Regelwerk lade(List<String> wurzeln) {
    List<Formatversion> versionen = new ArrayList<>();
    for (var wurzel : wurzeln) {
      for (var formatversion : ressourcen(wurzel + "*/formatversion.yaml")) {
        versionen.add(version(wurzel, verzeichnis(formatversion)));
      }
    }
    if (versionen.isEmpty()) {
      throw new Regelfehler("Keine Formatversion unter " + wurzeln);
    }
    try {
      return new Regelwerk(versionen);
    } catch (IllegalArgumentException e) {
      throw new Regelfehler(e.getMessage(), e);
    }
  }

  private Formatversion version(String wurzel, String name) {
    var anzeige = wurzel.replaceFirst("^classpath\\*?:", "") + name + "/";
    Map<String, byte[]> dateien = new TreeMap<>();
    for (var ressource : ressourcen(wurzel + name + "/**/*.yaml")) {
      var relativ = relativ(ressource, name);
      dateien.put(relativ, lies(ressource, anzeige + relativ));
    }
    Map<String, Yamlknoten> baeume = new HashMap<>();
    dateien.forEach((relativ, inhalt) -> baeume.put(relativ, baum(anzeige + relativ, inhalt)));
    var kopf = pflichtdatei(baeume, anzeige, "formatversion.yaml");
    var gueltigAb = datum(kopf.pflicht("gueltig_ab"));
    Map<String, Nachrichtenkennung> kennungen = new HashMap<>();
    for (var eintrag : kopf.pflicht("unh").eintraege()) {
      kennungen.put(eintrag.getKey(), kennung(eintrag.getValue()));
    }
    var pids = pruefidentifikatoren(pflichtdatei(baeume, anzeige, "pruefidentifikatoren.yaml"));
    var zeit = pflichtdatei(baeume, anzeige, "gemeinsam/zeit.yaml");
    var bedingungslader = new Bedingungslader(Bedingungslader.zeittabelle(tabelleBis(zeit)));
    Map<BedingungsId, Bedingung> gemeinsam = new HashMap<>();
    Map<Integer, Bedingungsausdruck> zeitbausteine = new HashMap<>();
    bedingungslader.lade(zeit.pflicht("bedingungen"), gemeinsam, zeitbausteine);
    bedingungslader.lade(
        pflichtdatei(baeume, anzeige, "gemeinsam/formate.yaml").pflicht("formate"),
        gemeinsam,
        zeitbausteine);
    for (var relativ : baeume.keySet()) {
      var typ = relativ.contains("/") ? relativ.substring(0, relativ.indexOf('/')) : "";
      if ((MIT_SCHABLONEN.contains(typ) || NUR_STRUKTUR.contains(typ))
          && !kennungen.containsKey(typ)) {
        throw kopf.fehler("unh." + typ + " fehlt, obwohl " + relativ + " vorliegt");
      }
    }
    Map<String, Nachrichtenregeln> regeln = new HashMap<>();
    for (var typ : MIT_SCHABLONEN) {
      if (!baeume.containsKey(typ + "/struktur.yaml")) {
        continue;
      }
      var nachrichtenkennung =
          Optional.ofNullable(kennungen.get(typ))
              .orElseThrow(() -> kopf.fehler("unh." + typ + " fehlt"));
      var struktur = Strukturlader.lade(pflichtdatei(baeume, anzeige, typ + "/struktur.yaml"));
      Map<BedingungsId, Bedingung> bedingungen = new HashMap<>(gemeinsam);
      bedingungslader.lade(
          pflichtdatei(baeume, anzeige, typ + "/bedingungen.yaml").pflicht("bedingungen"),
          bedingungen,
          zeitbausteine);
      Map<BedingungsId, Wirkung> wirkungen = new HashMap<>();
      bedingungen.forEach((id, bedingung) -> wirkungen.put(id, bedingung.wirkung()));
      var katalog =
          new Bedingungskatalog(
              wirkungen,
              zeitbausteine,
              Bedingungslader.pakete(
                  pflichtdatei(baeume, anzeige, typ + "/pakete.yaml").pflicht("pakete")));
      var schablonenlader =
          new Schablonenlader(struktur, new Normalisierer(katalog), nachrichtenkennung);
      Map<Pruefidentifikator, Pruefschablone> schablonen = new HashMap<>();
      baeume.forEach((relativ, baum) -> {
        if (relativ.startsWith(typ + "/") && PID_DATEI.matcher(relativ).matches()) {
          var schablone = schablonenlader.lade(baum);
          var angabe =
              pids.angabe(typ, schablone.pid())
                  .orElseThrow(() -> baum.kind("pid").fehler("fehlt in pruefidentifikatoren.yaml"));
          if (!angabe.schablone()) {
            throw baum.kind("pid").fehler("in pruefidentifikatoren.yaml mit schablone: false");
          }
          if (!relativ.equals(typ + "/" + schablone.pid().alsText() + ".yaml")) {
            throw baum.kind("pid").fehler("passt nicht zum Dateinamen");
          }
          schablonen.put(schablone.pid(), schablone);
        }
      });
      for (var angabe : pids.angaben()) {
        if (angabe.typ().equals(typ)
            && angabe.schablone()
            && !schablonen.containsKey(angabe.pid())) {
          throw new Regelfehler(
              anzeige
                  + typ
                  + "/"
                  + angabe.pid().alsText()
                  + ".yaml fehlt, laut pruefidentifikatoren.yaml mit Schablone");
        }
      }
      regeln.put(
          typ,
          new Nachrichtenregeln(
              struktur.migstruktur(), unb(struktur), katalog, bedingungen, schablonen));
    }
    for (var typ : NUR_STRUKTUR) {
      if (!baeume.containsKey(typ + "/struktur.yaml")) {
        continue;
      }
      var struktur = Strukturlader.lade(pflichtdatei(baeume, anzeige, typ + "/struktur.yaml"));
      regeln.put(
          typ,
          new Nachrichtenregeln(
              struktur.migstruktur(),
              unb(struktur),
              new Bedingungskatalog(Map.of(), Map.of(), Map.of()),
              Map.of(),
              Map.of()));
    }
    return new Formatversion(
        gueltigAb,
        new Regelstand(name, hash(dateien)),
        kennungen,
        regeln,
        pids,
        new Antwortregeln(
            erc(pflichtdatei(baeume, anzeige, "fehler/aperak.yaml")),
            fristtoleranz(kopf.pflicht("fristtoleranz_umstellung"))));
  }

  private static Optional<Segmentdefinition> unb(Strukturlader.Struktur struktur) {
    return struktur.segmente().values().stream()
        .map(Strukturlader.Segmentinfo::definition)
        .filter(definition -> definition.tag().equals("UNB"))
        .findFirst();
  }

  private Instant tabelleBis(Yamlknoten zeit) {
    Optional<Instant> bis = Optional.empty();
    for (var eintrag : zeit.pflicht("bedingungen").eintraege()) {
      var zone = eintrag.getValue().kind("praedikat").kind("zeitzone");
      if (zone.vorhanden() && zone.hat("liegt_in")) {
        var grenze = zone.pflicht("tabelle_bis");
        Instant zeitpunkt;
        try {
          zeitpunkt = Instant.parse(grenze.text());
        } catch (DateTimeParseException e) {
          throw grenze.fehler("kein Zeitpunkt in UTC", e);
        }
        bis = bis.filter(bisher -> bisher.isAfter(zeitpunkt)).or(() -> Optional.of(zeitpunkt));
      }
    }
    return bis.orElseThrow(() -> zeit.fehler("keine Zeitzonen-Bedingung mit tabelle_bis"));
  }

  private static ErcZuordnung erc(Yamlknoten datei) {
    Map<Verstossart, ErcZuordnung.Fehlercode> codes = new HashMap<>();
    for (var verstoss : datei.liste("verstoesse")) {
      if (!verstoss.hat("art")) {
        continue;
      }
      Verstossart art;
      try {
        art = Verstossart.valueOf(verstoss.text("art"));
      } catch (IllegalArgumentException e) {
        throw verstoss.kind("art").fehler("unbekannte Verstoßart " + verstoss.text("art"), e);
      }
      codes.put(art, new ErcZuordnung.Fehlercode(verstoss.text("erc"), verstoss.wahr("ort")));
    }
    for (var art : Verstossart.values()) {
      if (!codes.containsKey(art)) {
        throw datei.fehler("kein ERC für " + art);
      }
    }
    return new ErcZuordnung(codes);
  }

  private static List<Toleranzfenster> fristtoleranz(Yamlknoten toleranz) {
    List<Toleranzfenster> fenster = new ArrayList<>();
    for (var eintrag : toleranz.liste("fenster")) {
      if (!TAG_UND_ZEIT.matcher(eintrag.text("umstellung")).matches()) {
        continue;
      }
      var von = TAG_UND_ZEIT.matcher(eintrag.text("von"));
      var bis = TAG_UND_ZEIT.matcher(eintrag.text("bis"));
      if (!von.matches() || !bis.matches()) {
        throw eintrag.fehler("von und bis brauchen TT.MM. HH:MM");
      }
      fenster.add(
          new Toleranzfenster(
              MonthDay.of(Integer.parseInt(von.group(2)), Integer.parseInt(von.group(1))),
              LocalTime.of(Integer.parseInt(von.group(3)), Integer.parseInt(von.group(4))),
              MonthDay.of(Integer.parseInt(bis.group(2)), Integer.parseInt(bis.group(1))),
              LocalTime.of(Integer.parseInt(bis.group(3)), Integer.parseInt(bis.group(4)))));
    }
    return fenster;
  }

  private static Pruefidentifikatoren pruefidentifikatoren(Yamlknoten datei) {
    List<Pidangabe> angaben = new ArrayList<>();
    for (var typ : datei.pflicht("typen").eintraege()) {
      for (var pid : typ.getValue().liste("pids")) {
        Pruefidentifikator nummer;
        try {
          nummer = Pruefidentifikator.aus(pid.text("pid"));
        } catch (IllegalArgumentException e) {
          throw pid.kind("pid").fehler(e.getMessage(), e);
        }
        angaben.add(
            new Pidangabe(
                nummer,
                typ.getKey(),
                pid.text("bezeichnung"),
                pid.texte("absender"),
                pid.texte("empfaenger"),
                pid.wahr("empfaenger_lf"),
                pid.wahr("lieferant_zu_lieferant"),
                pid.wahr("schablone")));
      }
    }
    return new Pruefidentifikatoren(angaben);
  }

  private static Nachrichtenkennung kennung(Yamlknoten unh) {
    var komponenten = unh.pflicht("komponenten");
    var kennung =
        new Nachrichtenkennung(
            komponenten.text("0065"),
            komponenten.text("0052"),
            komponenten.text("0054"),
            komponenten.text("0051"),
            komponenten.text("0057"));
    var text =
        String.join(
            ":",
            kennung.typ(),
            kennung.version(),
            kennung.freigabe(),
            kennung.organisation(),
            kennung.anwendungscode());
    if (!unh.text("kennung").equals(text)) {
      throw unh.kind("kennung").fehler("passt nicht zu den Komponenten " + text);
    }
    return kennung;
  }

  private static LocalDate datum(Yamlknoten knoten) {
    try {
      return LocalDate.parse(knoten.text());
    } catch (DateTimeParseException e) {
      throw knoten.fehler("kein Datum JJJJ-MM-TT", e);
    }
  }

  private static Yamlknoten pflichtdatei(
      Map<String, Yamlknoten> baeume, String anzeige, String relativ) {
    var baum = baeume.get(relativ);
    if (baum == null) {
      throw new Regelfehler(anzeige + relativ + " fehlt");
    }
    return baum;
  }

  private Yamlknoten baum(String anzeige, byte[] inhalt) {
    try {
      for (var ereignis : new Parse(grenzen).parseInputStream(new ByteArrayInputStream(inhalt))) {
        if (ereignis.getEventId() == Event.ID.Alias) {
          throw new Regelfehler(anzeige + ": kein gültiges YAML: Aliase sind nicht erlaubt");
        }
      }
      return new Yamlknoten(mapper.readTree(inhalt), anzeige, "");
    } catch (JacksonException | YamlEngineException e) {
      throw new Regelfehler(anzeige + ": kein gültiges YAML: " + e.getMessage(), e);
    }
  }

  private static byte[] lies(Resource ressource, String anzeige) {
    try (InputStream eingabe = ressource.getInputStream()) {
      var inhalt = eingabe.readNBytes(HOECHSTENS_BYTES + 1);
      if (inhalt.length > HOECHSTENS_BYTES) {
        throw new Regelfehler(anzeige + ": größer als " + HOECHSTENS_BYTES + " Bytes");
      }
      return inhalt;
    } catch (IOException e) {
      throw new UncheckedIOException(anzeige, e);
    }
  }

  private static String hash(Map<String, byte[]> dateien) {
    try {
      var sha = MessageDigest.getInstance("SHA-256");
      dateien.forEach((relativ, inhalt) -> {
        sha.update(relativ.getBytes(StandardCharsets.UTF_8));
        sha.update((byte) 0);
        sha.update(inhalt);
      });
      return HexFormat.of().formatHex(sha.digest());
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private Resource[] ressourcen(String muster) {
    try {
      return resolver.getResources(muster);
    } catch (IOException e) {
      throw new UncheckedIOException(muster, e);
    }
  }

  private static String verzeichnis(Resource formatversion) {
    var pfad = url(formatversion);
    var ohneDatei = pfad.substring(0, pfad.lastIndexOf('/'));
    return ohneDatei.substring(ohneDatei.lastIndexOf('/') + 1);
  }

  private static String relativ(Resource ressource, String name) {
    var pfad = url(ressource);
    var marke = "/" + name + "/";
    return pfad.substring(pfad.lastIndexOf(marke) + marke.length());
  }

  private static String url(Resource ressource) {
    try {
      return ressource.getURL().toString();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
