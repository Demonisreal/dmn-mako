package de.dmnsoftware.mako.messwerte.internal.domain.lieferung;

import static de.dmnsoftware.mako.messwerte.api.Abweisungsgrund.EINHEIT_WIDERSPRICHT;
import static de.dmnsoftware.mako.messwerte.api.Abweisungsgrund.MELDEPUNKT_FEHLT;
import static de.dmnsoftware.mako.messwerte.api.Abweisungsgrund.UNVERWERTBAR;
import static de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe.ERSATZWERTBILDUNGSVERFAHREN;
import static de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe.GRUND_DER_ERSATZWERTBILDUNG;
import static de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe.KORREKTURGRUND;
import static de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe.MESSKLASSIFIZIERUNG;
import static de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe.PLAUSIBILISIERUNGSHINWEIS;

import de.dmnsoftware.edifact.kennung.Meldepunkt;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import de.dmnsoftware.mako.messwerte.api.Messwertart;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Energiemenge;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Messwertstatus;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zaehlerstand;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zusatzangabe;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class Lieferungsleser {

  private static final String STORNO = "1";
  private static final String KWH = "KWH";
  private static final long VIERTELSTUNDE_SEKUNDEN = Zeitraum.VIERTELSTUNDE.toSeconds();
  private static final Set<String> MIT_ANLASS =
      Set.of(
          ERSATZWERTBILDUNGSVERFAHREN,
          PLAUSIBILISIERUNGSHINWEIS,
          KORREKTURGRUND,
          GRUND_DER_ERSATZWERTBILDUNG);

  private static final class Mangel extends RuntimeException {

    private final Abweisungsgrund grund;

    Mangel(Abweisungsgrund grund, String detail) {
      super(detail, null, false, false);
      this.grund = grund;
    }
  }

  public Leseergebnis lesen(Mscons mscons, String mandant, UUID nachricht, UUID interchange) {
    var kopf =
        new Lieferungskopf(
            mandant,
            nachricht,
            interchange,
            mscons.pruefidentifikator().alsText(),
            mscons.absender().id(),
            mscons.dokumentennummer(),
            mscons.nachrichtendatum());
    try {
      return new Leseergebnis.Gelesen(lieferung(kopf, mscons), Inhaltspruefsumme.von(mscons));
    } catch (Mangel mangel) {
      return new Leseergebnis.Unverwertbar(mangel.grund, mangel.getMessage());
    }
  }

  private Lieferung lieferung(Lieferungskopf kopf, Mscons mscons) {
    if (mscons.nachrichtenfunktion().equals(STORNO)) {
      var referenz =
          mscons
              .stornoreferenz()
              .orElseThrow(() -> new Mangel(UNVERWERTBAR, "Storno ohne RFF+ACW"));
      return new Lieferung.Stornolieferung(kopf, referenz);
    }
    if (mscons.messreihen().isEmpty()) {
      throw new Mangel(MELDEPUNKT_FEHLT, "keine Messreihe");
    }
    if (mscons.messreihen().size() > 1) {
      throw new Mangel(UNVERWERTBAR, "mehr als ein Meldepunkt in der Nachricht");
    }
    var reihe = mscons.messreihen().getFirst();
    var meldepunkt =
        reihe
            .meldepunkt()
            .map(Meldepunkt::id)
            .orElseThrow(() -> new Mangel(MELDEPUNKT_FEHLT, "LOC+172 ohne Meldepunkt"));
    var zeiten =
        reihe.positionen().stream()
            .flatMap(position -> position.werte().stream())
            .map(Mscons.Messwert::zeit)
            .toList();
    if (zeiten.isEmpty()) {
      throw new Mangel(UNVERWERTBAR, "keine Werte");
    }
    if (zeiten.stream().allMatch(Mscons.Nutzungszeitpunkt.class::isInstance)) {
      return zaehlerstaende(kopf, meldepunkt, reihe);
    }
    if (!zeiten.stream().allMatch(Mscons.Messperiode.class::isInstance)) {
      throw new Mangel(UNVERWERTBAR, "Zeitpunkte und Zeiträume gemischt");
    }
    if (reihe.uebertragungszeitraum().isPresent()) {
      var zeitraum = reihe.uebertragungszeitraum().get();
      return new Lieferung.Lastganglieferung(
          kopf,
          meldepunkt,
          zeitraum(zeitraum.beginn(), zeitraum.ende()),
          lastgangteile(kopf, meldepunkt, reihe));
    }
    return new Lieferung.Energiemengenlieferung(
        kopf,
        meldepunkt,
        mscons.anforderungsreferenz().isPresent(),
        energiemengenteile(kopf, meldepunkt, reihe));
  }

  private List<Lieferungsteil<Viertelstundenwert>> lastgangteile(
      Lieferungskopf kopf, String meldepunkt, Mscons.Messreihe reihe) {
    var teile = new ArrayList<Lieferungsteil<Viertelstundenwert>>();
    var schluessel = new HashSet<Zeitreihenschluessel>();
    for (var position : reihe.positionen()) {
      var werte = new ArrayList<Viertelstundenwert>();
      var beginne = new HashSet<Instant>();
      for (var messwert : werte(position)) {
        var periode = (Mscons.Messperiode) messwert.zeit();
        if (!periode.ende().equals(periode.beginn().plus(Zeitraum.VIERTELSTUNDE))
            || periode.beginn().getEpochSecond() % VIERTELSTUNDE_SEKUNDEN != 0) {
          throw new Mangel(UNVERWERTBAR, "keine Viertelstunde im Raster: " + periode.beginn());
        }
        if (!beginne.add(periode.beginn())) {
          throw new Mangel(UNVERWERTBAR, "Viertelstunde doppelt: " + periode.beginn());
        }
        werte.add(
            new Viertelstundenwert(
                periode.beginn(),
                status(messwert),
                messwert.menge(),
                zusatzangaben(messwert, periode.beginn())));
      }
      werte.sort(Comparator.comparing(Viertelstundenwert::beginn));
      teile.add(
          new Lieferungsteil<>(
              eindeutig(schluessel, kopf, Messwertart.LASTGANG, meldepunkt, position, ""),
              einheit(position),
              zeitraum(werte.getFirst().beginn(), werte.getLast().ende()),
              werte));
    }
    return teile;
  }

  private Lieferung zaehlerstaende(Lieferungskopf kopf, String meldepunkt, Mscons.Messreihe reihe) {
    var teile = new ArrayList<Lieferungsteil<Zaehlerstand>>();
    var schluessel = new HashSet<Zeitreihenschluessel>();
    var geraet = reihe.geraetenummer().orElse("");
    for (var position : reihe.positionen()) {
      var werte = werte(position);
      if (werte.size() > 1) {
        throw new Mangel(UNVERWERTBAR, "mehr als ein Stand für " + position.kennzahl());
      }
      var messwert = werte.getFirst();
      var zeitpunkt = ((Mscons.Nutzungszeitpunkt) messwert.zeit()).zeitpunkt();
      var stand =
          new Zaehlerstand(
              zeitpunkt,
              status(messwert),
              messwert.menge(),
              messwert.ablesung(),
              messwert.aenderungszeitpunkt(),
              zusatzangaben(messwert, zeitpunkt));
      teile.add(
          new Lieferungsteil<>(
              eindeutig(schluessel, kopf, Messwertart.ZAEHLERSTAND, meldepunkt, position, geraet),
              einheit(position),
              zeitraum(zeitpunkt, zeitpunkt),
              List.of(stand)));
    }
    return new Lieferung.Zaehlerstandslieferung(kopf, meldepunkt, teile);
  }

  private List<Lieferungsteil<Energiemenge>> energiemengenteile(
      Lieferungskopf kopf, String meldepunkt, Mscons.Messreihe reihe) {
    var teile = new ArrayList<Lieferungsteil<Energiemenge>>();
    var schluessel = new HashSet<Zeitreihenschluessel>();
    for (var position : reihe.positionen()) {
      var mengen = new ArrayList<Energiemenge>();
      var beginne = new HashSet<Instant>();
      for (var messwert : werte(position)) {
        var periode = (Mscons.Messperiode) messwert.zeit();
        if (!periode.ende().isAfter(periode.beginn())) {
          throw new Mangel(UNVERWERTBAR, "Zeitraum ohne Dauer: " + periode.beginn());
        }
        if (!beginne.add(periode.beginn())) {
          throw new Mangel(UNVERWERTBAR, "Zeitraum doppelt: " + periode.beginn());
        }
        mengen.add(
            new Energiemenge(
                periode.beginn(),
                periode.ende(),
                status(messwert),
                messwert.menge(),
                zusatzangaben(messwert, periode.beginn())));
      }
      mengen.sort(Comparator.comparing(Energiemenge::beginn));
      var ende = mengen.stream().map(Energiemenge::ende).max(Instant::compareTo).orElseThrow();
      teile.add(
          new Lieferungsteil<>(
              eindeutig(schluessel, kopf, Messwertart.ENERGIEMENGE, meldepunkt, position, ""),
              einheit(position),
              zeitraum(mengen.getFirst().beginn(), ende),
              mengen));
    }
    return teile;
  }

  private static List<Mscons.Messwert> werte(Mscons.Position position) {
    if (position.werte().isEmpty()) {
      throw new Mangel(UNVERWERTBAR, "LIN ohne Werte: " + position.kennzahl());
    }
    return position.werte();
  }

  private static Zeitreihenschluessel eindeutig(
      Set<Zeitreihenschluessel> bisher,
      Lieferungskopf kopf,
      Messwertart art,
      String meldepunkt,
      Mscons.Position position,
      String geraet) {
    var schluessel =
        new Zeitreihenschluessel(kopf.mandant(), art, meldepunkt, position.kennzahl(), geraet);
    if (!bisher.add(schluessel)) {
      throw new Mangel(UNVERWERTBAR, "Kennzahl doppelt: " + position.kennzahl());
    }
    return schluessel;
  }

  private static String einheit(Mscons.Position position) {
    var einheiten =
        position.werte().stream()
            .map(messwert -> messwert.einheit().orElse(KWH))
            .distinct()
            .toList();
    if (einheiten.size() > 1) {
      throw new Mangel(EINHEIT_WIDERSPRICHT, position.kennzahl() + ": " + einheiten);
    }
    return einheiten.getFirst();
  }

  private static Messwertstatus status(Mscons.Messwert messwert) {
    return Messwertstatus.aus(messwert.status())
        .orElseThrow(() -> new Mangel(UNVERWERTBAR, "Status " + messwert.status().code()));
  }

  private static List<Zusatzangabe> zusatzangaben(Mscons.Messwert messwert, Instant beginn) {
    var angaben = new ArrayList<Zusatzangabe>();
    for (var angabe : messwert.statusangaben()) {
      var kategorie = angabe.kategorie();
      if (kategorie.equals(MESSKLASSIFIZIERUNG)) {
        var status =
            angabe.status().orElseThrow(() -> new Mangel(UNVERWERTBAR, "STS+10 ohne Status"));
        angaben.add(new Zusatzangabe(beginn, kategorie, status));
      } else if (MIT_ANLASS.contains(kategorie)) {
        var anlass =
            angabe
                .anlass()
                .orElseThrow(() -> new Mangel(UNVERWERTBAR, "STS+" + kategorie + " ohne Anlass"));
        angaben.add(new Zusatzangabe(beginn, kategorie, anlass));
      }
    }
    if (messwert.status() == Mscons.Messwertstatus.ERSATZWERT
        && !(hat(angaben, ERSATZWERTBILDUNGSVERFAHREN)
            && hat(angaben, GRUND_DER_ERSATZWERTBILDUNG))) {
      throw new Mangel(UNVERWERTBAR, "Ersatzwert ohne STS+Z32 und STS+Z40 bei " + beginn);
    }
    return angaben;
  }

  private static boolean hat(List<Zusatzangabe> angaben, String kategorie) {
    return angaben.stream().anyMatch(angabe -> angabe.kategorie().equals(kategorie));
  }

  private static Zeitraum zeitraum(Instant beginn, Instant ende) {
    if (ende.isBefore(beginn)) {
      throw new Mangel(UNVERWERTBAR, "Zeitraum endet vor dem Beginn: " + beginn);
    }
    return new Zeitraum(beginn, ende);
  }
}
