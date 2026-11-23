package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import de.dmnsoftware.edifact.syntax.Fundstelle;
import de.dmnsoftware.edifact.syntax.GelesenesSegment;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Anforderung;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.AusdruckParser;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Auswerter;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Bedingung;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.BedingungsId;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Bedingungsausdruck;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Folge;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.GenauEines;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Normalform;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Oder;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Paketmerkmal;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Praedikat;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Pruefstelle;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Und;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Verstossart;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Wahrheit;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Wirkung;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Zweig;
import de.dmnsoftware.mako.pruefung.internal.domain.regel.Zweigwahl;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Elementregel;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Gruppenregel;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Operand;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Pruefschablone;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Segmentregel;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Status;
import de.dmnsoftware.mako.pruefung.internal.domain.schablone.Statusangabe;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Elementdefinition;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Gruppendefinition;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Gruppeninstanz;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentbaum;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentdefinition;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentvorkommen;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Nachrichtenregeln;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

public final class Schablonenpruefer {

  private static final Function<Paketmerkmal, Wahrheit> OHNE_PAKET = _ -> Wahrheit.UNBEKANNT;

  private final Nachrichtenregeln regeln;
  private final Segment unb;
  private final Instant empfangenUm;
  private final Trennzeichen trennzeichen;
  private final Pruefzeit pruefzeit;

  public Schablonenpruefer(
      Nachrichtenregeln regeln,
      Segment unb,
      Instant empfangenUm,
      Trennzeichen trennzeichen,
      Pruefzeit pruefzeit) {
    this.regeln = regeln;
    this.unb = unb;
    this.empfangenUm = empfangenUm;
    this.trennzeichen = trennzeichen;
    this.pruefzeit = pruefzeit;
  }

  public Pruefbefund pruefe(
      Pruefschablone schablone,
      Segmentbaum baum,
      Gruppeninstanz beginn,
      int geschaeftsvorfall,
      Set<String> ohneInhalt) {
    var lauf = new Lauf(schablone, baum, geschaeftsvorfall, ohneInhalt);
    if (beginn.eltern().isEmpty()) {
      regeln.unb().ifPresent(definition -> lauf.umschlag(definition, beginn));
    }
    lauf.instanz(beginn);
    if (geschaeftsvorfall > 0) {
      lauf.zeitintervalle(beginn);
      lauf.zeitreihen(beginn);
    }
    return new Pruefbefund(lauf.verstoesse, List.copyOf(lauf.offen.values()));
  }

  private record Statuswahl(
      Optional<Status> status, Optional<Zweig> zweig, Optional<Anforderung> verletzt) {

    static final Statuswahl GREIFT_NICHT =
        new Statuswahl(Optional.empty(), Optional.empty(), Optional.empty());
  }

  private final class Lauf {

    private final Pruefschablone schablone;
    private final Segmentbaum baum;
    private final int geschaeftsvorfall;
    private final Set<String> ohneInhalt;
    private final List<Verstoss> verstoesse = new ArrayList<>();
    private final Map<String, NichtGeprueft> offen = new LinkedHashMap<>();

    Lauf(
        Pruefschablone schablone, Segmentbaum baum, int geschaeftsvorfall, Set<String> ohneInhalt) {
      this.schablone = schablone;
      this.baum = baum;
      this.geschaeftsvorfall = geschaeftsvorfall;
      this.ohneInhalt = ohneInhalt;
    }

    void umschlag(Segmentdefinition definition, Gruppeninstanz wurzel) {
      schablone
          .segment(definition.nr())
          .ifPresent(regel -> {
            var vorkommen =
                new Segmentvorkommen(
                    definition, new GelesenesSegment(unb, new Fundstelle(1, 0)), 0);
            for (var element : regel.elemente()) {
              definition
                  .element(element.de(), element.vorkommen())
                  .ifPresent(feld -> element(regel, element, feld, vorkommen, wurzel, true));
            }
          });
    }

    void zeitintervalle(Gruppeninstanz vorfall) {
      for (var intervall : regeln.zeitintervalle()) {
        if (!intervall.pids().contains(schablone.pid())) {
          continue;
        }
        intervall
            .verletzt(vorfall)
            .forEach(verletzung ->
                melde(
                    Verstossart.ZEITINTERVALL_NEGATIV,
                    new Fehlerort(
                        verletzung.beginn().segment().alsText(trennzeichen),
                        Optional.of(verletzung.ende().segment().alsText(trennzeichen))),
                    intervall.fundstelle()));
      }
    }

    void zeitreihen(Gruppeninstanz vorfall) {
      for (var zeitreihe : regeln.zeitreihen()) {
        if (!zeitreihe.pids().contains(schablone.pid())) {
          continue;
        }
        zeitreihe
            .verletzt(vorfall)
            .forEach(verletzung ->
                melde(
                    Verstossart.ZEITREIHE_UNVOLLSTAENDIG,
                    new Fehlerort(
                        verletzung.ort().segment().alsText(trennzeichen),
                        Optional.of(verletzung.detail())),
                    zeitreihe.fundstelle()));
      }
    }

    void instanz(Gruppeninstanz instanz) {
      pruefzeit.pruefe();
      for (var element : instanz.definition().inhalt()) {
        switch (element) {
          case Segmentdefinition segment when segment.tag().equals("UNT") -> {}
          case Segmentdefinition segment ->
              schablone.segment(segment.nr()).ifPresent(regel -> segment(regel, segment, instanz));
          case Gruppendefinition gruppe ->
              schablone
                  .gruppe(gruppe.ausloeser().nr())
                  .ifPresent(regel -> gruppe(regel, gruppe, instanz));
        }
      }
    }

    private void gruppe(Gruppenregel regel, Gruppendefinition definition, Gruppeninstanz eltern) {
      var instanzen =
          eltern.gruppen().stream().filter(instanz -> instanz.definition() == definition).toList();
      var wahl = status(regel.status(), stelle(eltern).fuer(definition), regel.name());
      if (wahl.status().isEmpty()) {
        return;
      }
      if (wahl.status().get() == Status.MUSS) {
        wahl.verletzt()
            .ifPresent(anforderung ->
                melde(
                    art(anforderung, instanzen.size()),
                    new Fehlerort(regel.name()),
                    anforderung,
                    regel.fundstelle()));
        if (instanzen.isEmpty() && wahl.verletzt().isEmpty() && !zaehltSelbst(wahl)) {
          melde(Verstossart.PFLICHT_FEHLT, new Fehlerort(regel.name()), regel.fundstelle());
        }
      }
      if (!ohneInhalt.contains(regel.oeffnet())) {
        instanzen.forEach(this::instanz);
      }
    }

    private void segment(Segmentregel regel, Segmentdefinition definition, Gruppeninstanz instanz) {
      var vorkommen =
          instanz.segmente().stream()
              .filter(segment -> segment.definition() == definition)
              .toList();
      var wahl = status(regel.status(), stelle(instanz).fuer(definition), regel.name());
      if (wahl.status().isEmpty()) {
        return;
      }
      boolean muss = wahl.status().get() == Status.MUSS;
      if (muss) {
        wahl.verletzt()
            .ifPresent(anforderung ->
                melde(
                    art(anforderung, vorkommen.size()),
                    new Fehlerort(regel.name()),
                    anforderung,
                    regel.fundstelle()));
        if (vorkommen.isEmpty() && wahl.verletzt().isEmpty() && !zaehltSelbst(wahl)) {
          melde(Verstossart.PFLICHT_FEHLT, new Fehlerort(regel.name()), regel.fundstelle());
        }
      }
      for (var segment : vorkommen) {
        for (var element : regel.elemente()) {
          segment
              .definition()
              .element(element.de(), element.vorkommen())
              .ifPresent(feld -> element(regel, element, feld, segment, instanz, muss));
        }
      }
    }

    private void element(
        Segmentregel segmentregel,
        Elementregel regel,
        Elementdefinition feld,
        Segmentvorkommen segment,
        Gruppeninstanz instanz,
        boolean muss) {
      var wert = segment.segment().komponente(feld.element(), feld.komponente());
      var stelle = stelle(instanz).im(segment);
      if (!wert.isEmpty()) {
        stelle = stelle.mitWert(wert);
      }
      var ort =
          new Fehlerort(segmentregel.name(), Optional.of(segment.segment().alsText(trennzeichen)));
      var ortName = segmentregel.name() + " DE" + regel.de();
      Optional<Operand> operand = Optional.empty();
      Optional<Anforderung> verletzt = Optional.empty();
      for (var angabe : regel.operanden()) {
        var wahl = waehle(angabe.form(), stelle, ortName, OHNE_PAKET);
        if (wahl instanceof Zweigwahl.GreiftNicht) {
          continue;
        }
        if (wahl instanceof Zweigwahl.Offen) {
          return;
        }
        operand = Optional.of(angabe.operand());
        if (wahl instanceof Zweigwahl.Verletzt(var _, var anforderung)) {
          verletzt = Optional.of(anforderung);
        }
        break;
      }
      boolean pflicht =
          operand.map(art -> art == Operand.X ? muss : art == Operand.M).orElse(false);
      if (wert.isEmpty()) {
        if (pflicht
            || regel.operanden().isEmpty() && muss && codeVerlangt(regel, stelle, ortName)) {
          melde(Verstossart.PFLICHT_FEHLT, ort, regel.fundstelle());
        }
        return;
      }
      if (pflicht) {
        verletzt.ifPresent(
            anforderung -> melde(art(anforderung, 1), ort, anforderung, regel.fundstelle()));
      }
      if (!regel.codes().isEmpty() && muss) {
        codes(regel, feld, wert, segment, instanz, stelle, ort, ortName);
      }
    }

    private boolean codeVerlangt(Elementregel regel, Pruefstelle stelle, String ort) {
      return regel.codes().stream()
          .filter(
              code -> code.angabe().operand() == Operand.X || code.angabe().operand() == Operand.M)
          .anyMatch(code ->
              !(waehle(code.angabe().form(), stelle, ort, OHNE_PAKET)
                  instanceof Zweigwahl.GreiftNicht));
    }

    private void codes(
        Elementregel regel,
        Elementdefinition feld,
        String wert,
        Segmentvorkommen segment,
        Gruppeninstanz instanz,
        Pruefstelle stelle,
        Fehlerort ort,
        String ortName) {
      Function<Paketmerkmal, Wahrheit> paket =
          merkmal -> {
            long anzahl = paketzahl(regel, feld, merkmal, segment, instanz);
            return Wahrheit.von(anzahl >= merkmal.mindestens() && anzahl <= merkmal.hoechstens());
          };
      boolean unklar = false;
      for (var code : regel.codes().stream().filter(code -> code.code().equals(wert)).toList()) {
        switch (waehle(code.angabe().form(), stelle, ortName, paket)) {
          case Zweigwahl.Erfuellt _ -> {
            return;
          }
          case Zweigwahl.Verletzt(var _, var anforderung) -> {
            var art =
                anforderung instanceof Anforderung.Paketzaehlung(var merkmal)
                    ? paketzahl(regel, feld, merkmal, segment, instanz) > merkmal.hoechstens()
                        ? Verstossart.PAKET_UEBERSCHRITTEN
                        : Verstossart.PFLICHT_FEHLT
                    : art(anforderung, 1);
            melde(art, ort, anforderung, code.fundstelle());
            return;
          }
          case Zweigwahl.Offen _ -> unklar = true;
          case Zweigwahl.GreiftNicht _ -> {}
        }
      }
      if (!unklar) {
        melde(Verstossart.CODE_NICHT_ERLAUBT, ort, regel.fundstelle());
      }
    }

    private long paketzahl(
        Elementregel regel,
        Elementdefinition feld,
        Paketmerkmal merkmal,
        Segmentvorkommen segment,
        Gruppeninstanz instanz) {
      var codes =
          regel.codes().stream()
              .filter(code -> enthaeltPaket(code.angabe().ausdruck(), merkmal.paket()))
              .map(code -> code.code())
              .toList();
      Stream<Segmentvorkommen> bereich;
      if (instanz.definition().ausloeser() == segment.definition()
          && instanz.eltern().isPresent()) {
        bereich =
            instanz.eltern().get().gruppen().stream()
                .filter(andere -> andere.definition() == instanz.definition())
                .map(Gruppeninstanz::ausloeser);
      } else {
        bereich =
            instanz.segmente().stream()
                .filter(andere -> andere.definition() == segment.definition());
      }
      return bereich
          .map(andere -> andere.segment().komponente(feld.element(), feld.komponente()))
          .filter(codes::contains)
          .count();
    }

    private boolean zaehltSelbst(Statuswahl wahl) {
      return wahl.zweig().stream()
          .flatMap(zweig -> zweig.anforderungen().stream())
          .anyMatch(anforderung ->
              anforderung instanceof Anforderung.Bedingung(var id)
                  && regeln.bedingungen().get(id).praedikat().orElse(null)
                      instanceof Praedikat.JeWertGenauEinmal);
    }

    private Statuswahl status(List<Statusangabe> angaben, Pruefstelle stelle, String ort) {
      for (var angabe : angaben) {
        switch (waehle(angabe.form(), stelle, ort, OHNE_PAKET)) {
          case Zweigwahl.GreiftNicht _ -> {}
          case Zweigwahl.Offen _ -> {
            return Statuswahl.GREIFT_NICHT;
          }
          case Zweigwahl.Erfuellt(var zweig) -> {
            return new Statuswahl(
                Optional.of(angabe.status()), Optional.of(zweig), Optional.empty());
          }
          case Zweigwahl.Verletzt(var zweig, var anforderung) -> {
            return new Statuswahl(
                Optional.of(angabe.status()), Optional.of(zweig), Optional.of(anforderung));
          }
        }
      }
      return Statuswahl.GREIFT_NICHT;
    }

    private Zweigwahl waehle(
        Normalform form, Pruefstelle stelle, String ort, Function<Paketmerkmal, Wahrheit> paket) {
      return Auswerter.waehle(
          form,
          id -> wahrheit(id, stelle, ort, true),
          anforderung ->
              switch (anforderung) {
                case Anforderung.Bedingung(var id) -> wahrheit(id, stelle, ort, false);
                case Anforderung.Paketzaehlung(var merkmal) -> paket.apply(merkmal);
                default -> Wahrheit.UNBEKANNT;
              });
    }

    private Wahrheit wahrheit(
        BedingungsId id, Pruefstelle stelle, String ort, boolean alsWaechter) {
      var bedingung = regeln.bedingungen().get(id);
      var praedikat =
          alsWaechter && bedingung.wirkung() == Wirkung.BEDINGTE_ANFORDERUNG
              ? bedingung.waechter()
              : bedingung.praedikat();
      if (praedikat.isEmpty()) {
        notiere(bedingung, ort, "ohne Prädikat, Prüfbarkeit " + bedingung.pruefbarkeit());
        return Wahrheit.UNBEKANNT;
      }
      var wahrheit = Auswerter.werte(praedikat.get(), stelle);
      if (wahrheit == Wahrheit.UNBEKANNT) {
        notiere(bedingung, ort, "nicht entscheidbar, Prüfbarkeit " + bedingung.pruefbarkeit());
      }
      return wahrheit;
    }

    private void notiere(Bedingung bedingung, String ort, String grund) {
      offen.putIfAbsent(
          bedingung.id().nummer() + "|" + ort,
          new NichtGeprueft(geschaeftsvorfall, Optional.of(bedingung.id()), ort, grund));
    }

    private Verstossart art(Anforderung anforderung, long vorkommen) {
      return switch (anforderung) {
        case Anforderung.Bedingung(var id) -> {
          var angabe = regeln.bedingungen().get(id).verstoss().orElseThrow();
          yield vorkommen == 0
              ? angabe.zuWenig().or(angabe::zuViel).orElseThrow()
              : angabe.zuViel().or(angabe::zuWenig).orElseThrow();
        }
        case Anforderung.Paketzaehlung _ -> Verstossart.PFLICHT_FEHLT;
        case Anforderung.GenauEine _, Anforderung.Auswahl _ -> Verstossart.FORMAT;
      };
    }

    private void melde(Verstossart art, Fehlerort ort, String fundstelle) {
      verstoesse.add(new Verstoss(art, geschaeftsvorfall, ort, Optional.empty(), fundstelle));
    }

    private void melde(Verstossart art, Fehlerort ort, Anforderung anforderung, String fundstelle) {
      var bedingung =
          anforderung instanceof Anforderung.Bedingung(var id)
              ? Optional.of(id)
              : Optional.<BedingungsId>empty();
      verstoesse.add(new Verstoss(art, geschaeftsvorfall, ort, bedingung, fundstelle));
    }

    private Pruefstelle stelle(Gruppeninstanz instanz) {
      return new Pruefstelle(baum, instanz, unb, regeln.unb(), empfangenUm);
    }
  }

  private static boolean enthaeltPaket(String ausdruck, int paket) {
    return !ausdruck.isEmpty() && enthaeltPaket(AusdruckParser.lies(ausdruck), paket);
  }

  private static boolean enthaeltPaket(Bedingungsausdruck ausdruck, int paket) {
    return switch (ausdruck) {
      case Paketmerkmal merkmal -> merkmal.paket() == paket;
      case Und(var teile) -> teile.stream().anyMatch(teil -> enthaeltPaket(teil, paket));
      case Oder(var teile) -> teile.stream().anyMatch(teil -> enthaeltPaket(teil, paket));
      case GenauEines(var teile) -> teile.stream().anyMatch(teil -> enthaeltPaket(teil, paket));
      case Folge(var teile) -> teile.stream().anyMatch(teil -> enthaeltPaket(teil, paket));
      default -> false;
    };
  }
}
