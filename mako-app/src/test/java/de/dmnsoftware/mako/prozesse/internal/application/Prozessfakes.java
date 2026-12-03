package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.kalender.Werktagsdateien;
import de.dmnsoftware.mako.prozesse.Prozessumgebung;
import de.dmnsoftware.mako.prozesse.internal.domain.belieferung.Messtechnik;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristenrechner;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendestatus;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Vorgangsschritt;
import de.dmnsoftware.mako.pruefung.api.Ausgangsbefund;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.CannotAcquireLockException;

final class Prozessfakes {

  final Fristenrechner rechner = new Fristenrechner(Werktagsdateien.laden());
  final List<Object> ereignisse = new ArrayList<>();
  final Vorgaengespeicher vorgaenge = new Vorgaengespeicher();
  final Lokationen marktlokationen = new Lokationen();
  final Lieferungen belieferungen = new Lieferungen();
  final Gelesen eingaenge = new Gelesen();
  final Fristspeicher fristen = new Fristspeicher();
  Clock uhr;

  Prozessfakes(Instant jetzt) {
    this.uhr = Clock.fixed(jetzt, ZoneOffset.UTC);
  }

  Lieferendesuche lieferendesuche() {
    return (mandant, malo, netzbetreiber, ende) ->
        vorgaenge.prozesse.values().stream()
            .filter(Prozess.Ende.class::isInstance)
            .map(Prozess.Ende.class::cast)
            .filter(lieferende -> lieferende.kopf().marktlokation().malo().equals(malo))
            .filter(lieferende -> lieferende.kopf().gegenpartei().equals(netzbetreiber))
            .filter(lieferende ->
                !lieferende.automat().status().abgeschlossen()
                    || (lieferende.automat().status() == Lieferendestatus.BELIEFERUNG_BLEIBT
                        && lieferende.automat().anfrage().zuordnungsbeginn().equals(ende)))
            .sorted(
                Comparator.comparing(
                        (Prozess.Ende lieferende) -> lieferende.automat().status().abgeschlossen())
                    .thenComparing(
                        lieferende -> lieferende.kopf().angelegtUm(), Comparator.reverseOrder()))
            .map(lieferende -> lieferende.kopf().id())
            .findFirst();
  }

  Nachrichtenversand versand() {
    return new Nachrichtenversand(
        (mandant, utilmd) -> new Ausgangsbefund.Fehlerfrei("test"), vorgaenge, ereignisse::add);
  }

  Vorgangsfuehrung fuehrung() {
    return new Vorgangsfuehrung(vorgaenge, belieferungen, rechner, ereignisse::add);
  }

  LieferbeginnAnlegen lieferbeginnAnlegen() {
    return new LieferbeginnAnlegen(
        vorgaenge, marktlokationen, versand(), fuehrung(), rechner, ereignisse::add, uhr);
  }

  NachrichtVerarbeiten nachrichtVerarbeiten() {
    return new NachrichtVerarbeiten(
        (mandant, nachricht) -> Prozessumgebung.ROHLINGE.get(nachricht),
        vorgaenge,
        marktlokationen,
        belieferungen,
        eingaenge,
        lieferendesuche(),
        versand(),
        fuehrung(),
        rechner,
        ereignisse::add,
        uhr);
  }

  final Map<String, ApiAnfragen.ApiAnfrage> anfragen = new HashMap<>();

  Lieferanmeldungen lieferanmeldungen() {
    ApiAnfragen speicher =
        new ApiAnfragen() {
          @Override
          public Optional<ApiAnfrage> zumSchluessel(String schluessel) {
            return Optional.ofNullable(anfragen.get(schluessel));
          }

          @Override
          public void merken(String schluessel, String fingerabdruck, UUID vorgang, Instant jetzt) {
            anfragen.put(schluessel, new ApiAnfrage(vorgang, fingerabdruck));
          }

          @Override
          public int aufraeumen(Instant vor) {
            return 0;
          }
        };
    return new Lieferanmeldungen(
        speicher, _ -> Optional.empty(), lieferbeginnAnlegen(), rechner, uhr);
  }

  VersandVerbuchen versandVerbuchen() {
    return new VersandVerbuchen(vorgaenge, fuehrung(), uhr);
  }

  FristBearbeiten fristBearbeiten() {
    return new FristBearbeiten(fristen, vorgaenge, fuehrung(), ereignisse::add);
  }

  <T> List<T> alle(Class<T> art) {
    return ereignisse.stream().filter(art::isInstance).map(art::cast).toList();
  }

  record Schritt(
      UUID vorgang,
      Vorgangsschritt<?, ?> schritt,
      Optional<UUID> nachricht,
      Map<String, String> details) {}

  final class Vorgaengespeicher implements Vorgaenge {

    final Map<UUID, Prozess> prozesse = new HashMap<>();
    final Map<String, UUID> referenzen = new HashMap<>();
    final Set<UUID> abgeschlossen = new HashSet<>();
    final List<Schritt> schritte = new ArrayList<>();

    @Override
    public void anlegen(Prozess prozess, List<Aktion> aktionen, Instant jetzt) {
      prozesse.put(prozess.kopf().id(), prozess);
      fristen.setzen(prozess.kopf().id(), aktionen);
    }

    @Override
    public void fortschreiben(
        Prozess prozess,
        Vorgangsschritt<?, ?> schritt,
        Optional<UUID> nachricht,
        Map<String, String> details,
        Instant jetzt) {
      schritte.add(new Schritt(prozess.kopf().id(), schritt, nachricht, details));
      for (var aktion : schritt.aktionen()) {
        switch (aktion) {
          case Aktion.VorgangAbschliessen() -> abgeschlossen.add(prozess.kopf().id());
          case Aktion.VorgangWiedereroeffnen() -> abgeschlossen.remove(prozess.kopf().id());
          default -> {}
        }
      }
      fristen.setzen(prozess.kopf().id(), schritt.aktionen());
    }

    @Override
    public Optional<Prozess> laden(UUID vorgang) {
      return Optional.ofNullable(prozesse.get(vorgang));
    }

    @Override
    public Optional<UUID> zurReferenz(Referenzart art, String partner, String wert) {
      return Optional.ofNullable(referenzen.get(art + "|" + partner + "|" + wert));
    }

    @Override
    public void verweisen(UUID vorgang, Referenzart art, String partner, String wert) {
      referenzen.put(art + "|" + partner + "|" + wert, vorgang);
    }

    @Override
    public Optional<UUID> offenerLieferbeginn(UUID marktlokation, LocalDate zuordnungsbeginn) {
      return prozesse.values().stream()
          .filter(Prozess.Beginn.class::isInstance)
          .map(Prozess.Beginn.class::cast)
          .filter(beginn -> beginn.kopf().marktlokation().id().equals(marktlokation))
          .filter(beginn -> beginn.automat().zuordnungsbeginn().equals(zuordnungsbeginn))
          .filter(beginn -> !abgeschlossen.contains(beginn.kopf().id()))
          .map(beginn -> beginn.kopf().id())
          .findFirst();
    }

    Prozess einziger() {
      return prozesse.values().stream()
          .reduce((eins, zwei) -> {
            throw new AssertionError("mehr als ein Vorgang");
          })
          .orElseThrow();
    }
  }

  static final class Lokationen implements Marktlokationen {

    final Map<String, Marktlokation> lokationen = new HashMap<>();
    final Map<UUID, Set<String>> melos = new HashMap<>();

    @Override
    public Optional<Marktlokation> zurMalo(String malo) {
      return Optional.ofNullable(lokationen.get(malo));
    }

    @Override
    public Marktlokation anlegen(String malo, String netzbetreiber) {
      var marktlokation =
          new Marktlokation(UUID.randomUUID(), malo, netzbetreiber, Messtechnik.UNBEKANNT);
      lokationen.put(malo, marktlokation);
      return marktlokation;
    }

    @Override
    public void meloMerken(UUID marktlokation, String melo) {
      melos.computeIfAbsent(marktlokation, _ -> new HashSet<>()).add(melo);
    }
  }

  static final class Lieferungen implements Belieferungen {

    final List<Belieferung> belieferungen = new ArrayList<>();

    @Override
    public Optional<Belieferung> am(UUID marktlokation, LocalDate tag) {
      return belieferungen.stream()
          .filter(belieferung -> belieferung.marktlokation().equals(marktlokation))
          .filter(belieferung -> !belieferung.beginn().isAfter(tag))
          .filter(belieferung -> belieferung.ende().filter(ende -> !ende.isAfter(tag)).isEmpty())
          .findFirst();
    }

    @Override
    public boolean ueberschneidet(UUID marktlokation, LocalDate beginn) {
      return belieferungen.stream()
          .filter(belieferung -> belieferung.marktlokation().equals(marktlokation))
          .anyMatch(
              belieferung -> belieferung.ende().filter(ende -> !ende.isAfter(beginn)).isEmpty());
    }

    @Override
    public void anlegen(
        UUID marktlokation,
        String kundennummer,
        LocalDate beginn,
        Optional<LocalDate> vertragsbindungBis) {
      belieferungen.add(
          new Belieferung(
              UUID.randomUUID(),
              marktlokation,
              kundennummer,
              beginn,
              Optional.empty(),
              vertragsbindungBis));
    }

    @Override
    public void beenden(UUID marktlokation, LocalDate ende) {
      belieferungen.replaceAll(belieferung ->
          belieferung.marktlokation().equals(marktlokation)
              ? new Belieferung(
                  belieferung.id(),
                  marktlokation,
                  belieferung.kundennummer(),
                  belieferung.beginn(),
                  Optional.of(ende),
                  belieferung.vertragsbindungBis())
              : belieferung);
    }
  }

  static final class Gelesen implements Eingaenge {

    final Set<String> gelesen = new HashSet<>();

    @Override
    public boolean erstmals(UUID nachricht, String vorgangsnummer, Instant jetzt) {
      return gelesen.add(nachricht + "|" + vorgangsnummer);
    }
  }

  static final class Fristspeicher implements Fristen {

    final Map<UUID, Fristzeile> zeilen = new HashMap<>();
    final Set<UUID> gesperrt = new HashSet<>();
    int konflikte;

    void setzen(UUID vorgang, List<Aktion> aktionen) {
      for (var aktion : aktionen) {
        if (aktion instanceof Aktion.FristSetzen(Fristart art, var termin)) {
          zeilen.values().removeIf(zeile -> zeile.vorgang().equals(vorgang) && zeile.art() == art);
          var id = UUID.randomUUID();
          zeilen.put(
              id,
              switch (termin) {
                case Fristergebnis.Faellig(var faellig, var erinnern) ->
                    new Fristzeile(id, vorgang, art, false, Optional.of(faellig), erinnern);
                case Fristergebnis.KalenderLuecke _ ->
                    new Fristzeile(id, vorgang, art, false, Optional.empty(), Optional.empty());
              });
        }
      }
    }

    Fristzeile zeile(UUID vorgang, Fristart art) {
      return zeilen.values().stream()
          .filter(zeile -> zeile.vorgang().equals(vorgang) && zeile.art() == art)
          .findFirst()
          .orElseThrow();
    }

    @Override
    public Optional<Fristzeile> sperren(UUID frist) {
      if (konflikte > 0) {
        konflikte--;
        throw new CannotAcquireLockException("deadlock detected");
      }
      return gesperrt.contains(frist) ? Optional.empty() : Optional.ofNullable(zeilen.get(frist));
    }

    final Map<UUID, Zurueckgestellt> zurueckgestellt = new HashMap<>();

    record Zurueckgestellt(int fehlversuche, Optional<Instant> naechsterVersuch) {}

    @Override
    public void zurueckstellen(UUID frist, int fehlversuche, Optional<Instant> naechsterVersuch) {
      zurueckgestellt.put(frist, new Zurueckgestellt(fehlversuche, naechsterVersuch));
    }

    @Override
    public void erinnert(UUID frist) {
      var zeile = zeilen.get(frist);
      zeilen.put(
          frist,
          new Fristzeile(
              zeile.id(),
              zeile.vorgang(),
              zeile.art(),
              true,
              zeile.faelligUm(),
              zeile.erinnernUm()));
    }
  }
}
