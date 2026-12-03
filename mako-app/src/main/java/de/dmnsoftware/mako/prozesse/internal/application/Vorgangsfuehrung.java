package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.mako.prozesse.api.Klaerungsgrund;
import de.dmnsoftware.mako.prozesse.api.Prioritaet;
import de.dmnsoftware.mako.prozesse.api.VorgangAbgeschlossen;
import de.dmnsoftware.mako.prozesse.api.VorgangInKlaerung;
import de.dmnsoftware.mako.prozesse.api.VorgangWiedereroeffnet;
import de.dmnsoftware.mako.prozesse.api.Vorgangsergebnis;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristenrechner;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Vorgangsschritt;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
class Vorgangsfuehrung {

  private final Vorgaenge vorgaenge;
  private final Belieferungen belieferungen;
  private final Fristenrechner rechner;
  private final ApplicationEventPublisher ereignisse;

  Vorgangsfuehrung(
      Vorgaenge vorgaenge,
      Belieferungen belieferungen,
      Fristenrechner rechner,
      ApplicationEventPublisher ereignisse) {
    this.vorgaenge = vorgaenge;
    this.belieferungen = belieferungen;
    this.rechner = rechner;
    this.ereignisse = ereignisse;
  }

  void anwenden(
      Prozess prozess,
      Object ereignis,
      Optional<UUID> nachricht,
      Optional<String> code,
      Instant jetzt) {
    Vorgangsschritt<?, ?> schritt =
        switch (prozess) {
          case Prozess.Beginn beginn ->
              beginn.automat().anwenden((Lieferbeginnereignis) ereignis, rechner);
          case Prozess.Ende ende -> ende.automat().anwenden((Lieferendeereignis) ereignis, rechner);
        };
    vorgaenge.fortschreiben(
        prozess,
        schritt,
        nachricht,
        code.map(wert -> Map.of("code", wert)).orElse(Map.of()),
        jetzt);
    ausfuehren(prozess, schritt.aktionen(), code, jetzt);
  }

  void ausfuehren(Prozess prozess, List<Aktion> aktionen, Optional<String> code, Instant jetzt) {
    var kopf = prozess.kopf();
    var abschluss =
        aktionen.contains(new Aktion.VorgangAbschliessen())
            ? Optional.of(
                new VorgangAbgeschlossen(
                    UUID.randomUUID(),
                    kopf.mandant(),
                    kopf.id(),
                    kopf.art(),
                    kopf.marktlokation().malo(),
                    Vorgangsergebnis.valueOf(prozess.status()),
                    code,
                    jetzt))
            : Optional.<VorgangAbgeschlossen>empty();
    var wiedereroeffnung =
        aktionen.contains(new Aktion.VorgangWiedereroeffnen())
            ? Optional.of(
                new VorgangWiedereroeffnet(
                    UUID.randomUUID(),
                    kopf.mandant(),
                    kopf.id(),
                    kopf.art(),
                    kopf.marktlokation().malo(),
                    jetzt))
            : Optional.<VorgangWiedereroeffnet>empty();
    for (var aktion : aktionen) {
      switch (aktion) {
        case Aktion.BelieferungAnlegen(var beginn) -> {
          if (belieferungen.ueberschneidet(kopf.marktlokation().id(), beginn)) {
            ereignisse.publishEvent(
                new VorgangInKlaerung(
                    UUID.randomUUID(),
                    kopf.mandant(),
                    kopf.id(),
                    Klaerungsgrund.BELIEFERUNG_UEBERLAPPT,
                    Prioritaet.HOCH,
                    Optional.empty(),
                    jetzt,
                    abschluss,
                    wiedereroeffnung));
          } else {
            belieferungen.anlegen(
                kopf.marktlokation().id(),
                kopf.kundennummer().orElseThrow(),
                beginn,
                kopf.vertragsbindungBis());
          }
        }
        case Aktion.BelieferungBeenden(var ende) ->
            belieferungen.beenden(kopf.marktlokation().id(), ende);
        case Aktion.KlaerungMelden(var grund, var prioritaet) ->
            ereignisse.publishEvent(
                new VorgangInKlaerung(
                    UUID.randomUUID(),
                    kopf.mandant(),
                    kopf.id(),
                    Klaerungsgrund.valueOf(grund.name()),
                    Prioritaet.valueOf(prioritaet.name()),
                    code,
                    jetzt,
                    abschluss,
                    wiedereroeffnung));
        case Aktion.VorgangAbschliessen() -> ereignisse.publishEvent(abschluss.orElseThrow());
        case Aktion.VorgangWiedereroeffnen() ->
            ereignisse.publishEvent(wiedereroeffnung.orElseThrow());
        case Aktion.FristSetzen _,
            Aktion.FristErledigen _,
            Aktion.FristAufheben _,
            Aktion.AnmeldungSenden _,
            Aktion.BeendigungsantwortSenden _ -> {}
      }
    }
  }
}
