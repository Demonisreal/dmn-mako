package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import de.dmnsoftware.mako.prozesse.api.Vorgangsart;
import de.dmnsoftware.mako.prozesse.internal.application.Marktlokation;
import de.dmnsoftware.mako.prozesse.internal.application.Prozess;
import de.dmnsoftware.mako.prozesse.internal.application.Referenzart;
import de.dmnsoftware.mako.prozesse.internal.application.Vorgaenge;
import de.dmnsoftware.mako.prozesse.internal.application.Vorgangskopf;
import de.dmnsoftware.mako.prozesse.internal.domain.belieferung.Messtechnik;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Friststand;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginn;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnstatus;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsanfrage;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Beendigungsentscheidung;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferende;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendestatus;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Uebergang;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Vorgangsschritt;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class JpaVorgaenge implements Vorgaenge {

  private final VorgangRepository vorgaenge;
  private final VorgangsschrittRepository schritte;
  private final FristRepository fristen;
  private final VorgangsreferenzRepository referenzen;
  private final MarktlokationRepository marktlokationen;

  JpaVorgaenge(
      VorgangRepository vorgaenge,
      VorgangsschrittRepository schritte,
      FristRepository fristen,
      VorgangsreferenzRepository referenzen,
      MarktlokationRepository marktlokationen) {
    this.vorgaenge = vorgaenge;
    this.schritte = schritte;
    this.fristen = fristen;
    this.referenzen = referenzen;
    this.marktlokationen = marktlokationen;
  }

  @Override
  public void anlegen(Prozess prozess, List<Aktion> aktionen, Instant jetzt) {
    var kopf = prozess.kopf();
    var vorgang =
        new VorgangEntity(
            kopf.id(),
            kopf.art().name(),
            kopf.marktlokation().id(),
            kopf.gegenpartei(),
            zuordnungsbeginn(prozess),
            kopf.vorgangsnummer(),
            kopf.kundennummer().orElse(null),
            kopf.vertragsbindungBis().orElse(null),
            jetzt);
    if (prozess instanceof Prozess.Ende ende) {
      var anfrage = ende.automat().anfrage();
      vorgang.anfrage(
          anfrage.uebertragungstagAnmeldung(),
          anfrage.eingegangenUm(),
          anfrage.messtechnik().name(),
          ende.automat().entscheidung() instanceof Beendigungsentscheidung.Zustimmung
              ? "ZUSTIMMUNG"
              : "WIDERSPRUCH",
          ende.automat().entscheidung().code());
    }
    stand(vorgang, prozess, jetzt);
    vorgaenge.save(vorgang);
    fristenSchreiben(kopf.id(), 0, aktionen, prozess.fristen());
  }

  @Override
  public void fortschreiben(
      Prozess prozess,
      Vorgangsschritt<?, ?> schritt,
      Optional<UUID> nachricht,
      Map<String, String> details,
      Instant jetzt) {
    var vorgang = vorgaenge.findById(prozess.kopf().id()).orElseThrow();
    stand(vorgang, prozess, jetzt);
    for (var aktion : schritt.aktionen()) {
      switch (aktion) {
        case Aktion.VorgangAbschliessen() -> vorgang.abgeschlossen(true);
        case Aktion.VorgangWiedereroeffnen() -> vorgang.abgeschlossen(false);
        default -> {}
      }
    }
    vorgaenge.saveAndFlush(vorgang);
    schritte.save(
        new VorgangsschrittEntity(
            UUID.randomUUID(),
            vorgang.id(),
            schritt.nummer(),
            ereignisart(schritt.ereignis()),
            schritt.von().name(),
            schritt.nach().name(),
            switch (schritt.uebergang()) {
              case Uebergang.Weiter<?> _ -> "WEITER";
              case Uebergang.Selbst<?> _ -> "SELBST";
              case Uebergang.Verboten<?> _ -> "VERWORFEN";
            },
            nachricht.orElse(null),
            details,
            jetzt));
    fristenSchreiben(vorgang.id(), schritt.nummer(), schritt.aktionen(), prozess.fristen());
  }

  @Override
  public Optional<Prozess> laden(UUID id) {
    return vorgaenge.findById(id).map(this::prozess);
  }

  @Override
  public Optional<UUID> zurReferenz(Referenzart art, String partner, String wert) {
    return referenzen
        .findById(new VorgangsreferenzEntity.Schluessel(art.name(), partner, wert))
        .map(VorgangsreferenzEntity::vorgang);
  }

  @Override
  public void verweisen(UUID vorgang, Referenzart art, String partner, String wert) {
    referenzen.save(
        new VorgangsreferenzEntity(
            new VorgangsreferenzEntity.Schluessel(art.name(), partner, wert), vorgang));
  }

  @Override
  public Optional<UUID> offenerLieferbeginn(UUID marktlokation, LocalDate zuordnungsbeginn) {
    return vorgaenge
        .findByArtAndMarktlokationAndZuordnungsbeginnAndAbgeschlossenFalse(
            Vorgangsart.LIEFERBEGINN.name(), marktlokation, zuordnungsbeginn)
        .map(VorgangEntity::id);
  }

  @Override
  public Optional<UUID> offenesLieferende(UUID marktlokation) {
    return vorgaenge
        .findFirstByArtAndMarktlokationAndAbgeschlossenFalseOrderByAngelegtUmDesc(
            Vorgangsart.LIEFERENDE.name(), marktlokation)
        .map(VorgangEntity::id);
  }

  private Prozess prozess(VorgangEntity vorgang) {
    var marktlokation = marktlokationen.findById(vorgang.marktlokation()).orElseThrow();
    var kopf =
        new Vorgangskopf(
            vorgang.id(),
            vorgang.mandant(),
            Vorgangsart.valueOf(vorgang.art()),
            new Marktlokation(
                marktlokation.id(),
                marktlokation.malo(),
                marktlokation.netzbetreiber(),
                Messtechnik.valueOf(marktlokation.messtechnik())),
            vorgang.gegenpartei(),
            vorgang.vorgangsnummer(),
            vorgang.angelegtUm(),
            Optional.ofNullable(vorgang.kundennummer()),
            Optional.ofNullable(vorgang.vertragsbindungBis()));
    var stand = friststand(vorgang.id());
    return switch (kopf.art()) {
      case LIEFERBEGINN ->
          new Prozess.Beginn(
              kopf,
              new Lieferbeginn(
                  Lieferbeginnstatus.valueOf(vorgang.status()),
                  vorgang.schrittnummer(),
                  stand,
                  vorgang.zuordnungsbeginn()));
      case LIEFERENDE -> {
        var anfrage =
            new Beendigungsanfrage(
                vorgang.anfrageEingegangenUm(),
                vorgang.uebertragungstagAnmeldung(),
                vorgang.zuordnungsbeginn(),
                Optional.ofNullable(vorgang.vertragsbindungBis()),
                Messtechnik.valueOf(vorgang.messtechnik()));
        Beendigungsentscheidung entscheidung =
            vorgang.entscheidung().equals("ZUSTIMMUNG")
                ? new Beendigungsentscheidung.Zustimmung(
                    vorgang.entscheidungCode(), vorgang.zuordnungsbeginn())
                : new Beendigungsentscheidung.Widerspruch(vorgang.entscheidungCode());
        yield new Prozess.Ende(
            kopf,
            new Lieferende(
                Lieferendestatus.valueOf(vorgang.status()),
                vorgang.schrittnummer(),
                stand,
                anfrage,
                entscheidung,
                Optional.ofNullable(vorgang.zuordnungsende()),
                vorgang.antwortQuittiert()));
      }
    };
  }

  private Map<Fristart, Friststand> friststand(UUID vorgang) {
    Map<Fristart, Friststand> stand = new EnumMap<>(Fristart.class);
    for (var frist : fristen.findByVorgang(vorgang)) {
      stand.put(
          Fristart.valueOf(frist.art()),
          frist.status().equals("ERINNERT")
              ? Friststand.OFFEN
              : Friststand.valueOf(frist.status()));
    }
    return stand;
  }

  private void fristenSchreiben(
      UUID vorgang, int schrittnummer, List<Aktion> aktionen, Map<Fristart, Friststand> stand) {
    Map<String, FristEntity> vorhanden = new HashMap<>();
    fristen.findByVorgang(vorgang).forEach(frist -> vorhanden.put(frist.art(), frist));
    for (var aktion : aktionen) {
      if (aktion instanceof Aktion.FristSetzen(var art, var termin)) {
        var frist =
            vorhanden.computeIfAbsent(
                art.name(), name -> new FristEntity(UUID.randomUUID(), vorgang, name));
        switch (termin) {
          case Fristergebnis.Faellig(var faelligUm, var erinnernUm) ->
              frist.termin(schrittnummer, faelligUm, erinnernUm.orElse(null));
          case Fristergebnis.KalenderLuecke(var jahr) ->
              frist.nichtBerechenbar(schrittnummer, jahr.getValue());
        }
      }
    }
    stand.forEach((art, friststand) -> {
      var frist = vorhanden.get(art.name());
      if (frist != null && friststand != Friststand.OFFEN) {
        frist.status(friststand.name());
      }
    });
    vorhanden.values().forEach(fristen::save);
  }

  private static void stand(VorgangEntity vorgang, Prozess prozess, Instant jetzt) {
    switch (prozess) {
      case Prozess.Beginn beginn ->
          vorgang.stand(
              beginn.automat().status().name(),
              beginn.automat().schrittnummer(),
              null,
              false,
              jetzt);
      case Prozess.Ende ende ->
          vorgang.stand(
              ende.automat().status().name(),
              ende.automat().schrittnummer(),
              ende.automat().zuordnungsende().orElse(null),
              ende.automat().antwortQuittiert(),
              jetzt);
    }
  }

  private static LocalDate zuordnungsbeginn(Prozess prozess) {
    return switch (prozess) {
      case Prozess.Beginn beginn -> beginn.automat().zuordnungsbeginn();
      case Prozess.Ende ende -> ende.automat().anfrage().zuordnungsbeginn();
    };
  }

  private static String ereignisart(Object ereignis) {
    return switch (ereignis) {
      case Lieferbeginnereignis lieferbeginn -> lieferbeginn.art().name();
      case Lieferendeereignis lieferende -> lieferende.art().name();
      default -> throw new IllegalArgumentException("Unbekanntes Ereignis " + ereignis);
    };
  }
}
