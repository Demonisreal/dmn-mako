package de.dmnsoftware.mako.prozesse.internal.domain;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.stream.Collectors.joining;

import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.AnmeldungSenden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.BeendigungsantwortSenden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.BelieferungAnlegen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.BelieferungBeenden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.FristAufheben;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.FristErledigen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.FristSetzen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.KlaerungMelden;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.VorgangAbschliessen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.VorgangWiedereroeffnen;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Uebergang;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Uebergang.Selbst;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Uebergang.Verboten;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Uebergang.Weiter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.params.provider.Arguments;

public final class Uebergangstabelle {

  private static final String KOPF = "zustand;ereignis;folge;aktionen;quelle";

  private final Map<String, Zeile> zeilen;

  private Uebergangstabelle(Map<String, Zeile> zeilen) {
    this.zeilen = zeilen;
  }

  public record Zeile(String folge, String aktionen, String quelle) {}

  public static Uebergangstabelle laden(String pfad) {
    var zeilen = new LinkedHashMap<String, Zeile>();
    var text = text(pfad).lines().toList();
    if (!text.getFirst().equals(KOPF)) {
      throw new IllegalStateException(pfad + " beginnt nicht mit " + KOPF);
    }
    for (int i = 1; i < text.size(); i++) {
      var felder = text.get(i).split(";", -1);
      if (felder.length != 5 || Arrays.stream(felder).anyMatch(String::isBlank)) {
        throw new IllegalStateException(pfad + " Zeile " + (i + 1) + " hat nicht fünf Felder");
      }
      var zelle = zelle(felder[0], felder[1]);
      if (zeilen.put(zelle, new Zeile(felder[2], felder[3], felder[4])) != null) {
        throw new IllegalStateException(pfad + " Zeile " + (i + 1) + ": " + zelle + " doppelt");
      }
    }
    return new Uebergangstabelle(zeilen);
  }

  public Set<String> zellen() {
    return zeilen.keySet();
  }

  public Zeile zeile(Enum<?> zustand, Enum<?> ereignis) {
    var zeile = zeilen.get(zelle(zustand.name(), ereignis.name()));
    if (zeile == null) {
      throw new AssertionError("Keine Zeile für " + zustand + " bei " + ereignis);
    }
    return zeile;
  }

  public static <Z extends Enum<Z>, E extends Enum<E>> Stream<Arguments> kreuzprodukt(
      Class<Z> zustaende, Class<E> ereignisse) {
    return Arrays.stream(zustaende.getEnumConstants())
        .flatMap(zustand ->
            Arrays.stream(ereignisse.getEnumConstants())
                .map(ereignis -> Arguments.of(zustand, ereignis)));
  }

  public static List<String> zellen(Stream<Arguments> kreuzprodukt) {
    return kreuzprodukt
        .map(Arguments::get)
        .map(paar -> zelle(((Enum<?>) paar[0]).name(), ((Enum<?>) paar[1]).name()))
        .toList();
  }

  public static String folge(Uebergang<?> uebergang) {
    return switch (uebergang) {
      case Weiter<?> weiter -> weiter.zustand().name();
      case Selbst<?> _ -> "SELBST";
      case Verboten<?> _ -> "VERBOTEN";
    };
  }

  public static String aktionen(List<Aktion> aktionen) {
    return aktionen.isEmpty()
        ? "-"
        : aktionen.stream().map(Uebergangstabelle::kurzform).collect(joining("|"));
  }

  private static String kurzform(Aktion aktion) {
    return switch (aktion) {
      case AnmeldungSenden _ -> "AnmeldungSenden";
      case BeendigungsantwortSenden _ -> "BeendigungsantwortSenden";
      case FristSetzen(var art, var _) -> "FristSetzen(" + art + ")";
      case FristErledigen(var art) -> "FristErledigen(" + art + ")";
      case FristAufheben(var art) -> "FristAufheben(" + art + ")";
      case BelieferungAnlegen _ -> "BelieferungAnlegen";
      case BelieferungBeenden _ -> "BelieferungBeenden";
      case KlaerungMelden(var grund, var prioritaet) ->
          "KlaerungMelden(" + grund + ", " + prioritaet + ")";
      case VorgangAbschliessen _ -> "VorgangAbschliessen";
      case VorgangWiedereroeffnen _ -> "VorgangWiedereroeffnen";
    };
  }

  private static String zelle(String zustand, String ereignis) {
    return zustand + " bei " + ereignis;
  }

  private static String text(String pfad) {
    try (var ein = Uebergangstabelle.class.getClassLoader().getResourceAsStream(pfad)) {
      if (ein == null) {
        throw new IllegalStateException(pfad + " fehlt im Klassenpfad");
      }
      return new String(ein.readAllBytes(), UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
