package de.dmnsoftware.mako.messwerte.internal.application;

import de.dmnsoftware.mako.messwerte.api.MesswertUnplausibel;
import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.domain.ersatz.Ersatzwert;
import de.dmnsoftware.mako.messwerte.internal.domain.ersatz.Ersatzwertbildung;
import de.dmnsoftware.mako.messwerte.internal.domain.ersatz.Vergleichstag;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.Lueckensuche;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.OffenerBefund;
import de.dmnsoftware.mako.messwerte.internal.domain.plausibel.Plausibilisierung;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class Lueckenlauf {

  private static final Set<Plausibilitaetsregel> LUECKE = Set.of(Plausibilitaetsregel.LUECKE);

  private final Laufsperre laufsperre;
  private final Lieferungen lieferungen;
  private final Befunde befunde;
  private final Messwerte messwerte;
  private final Ersatzwerte ersatzwerte;
  private final Ersatzwertbildung ersatzwertbildung;
  private final Importregeln regeln;
  private final ApplicationEventPublisher ereignisse;
  private final Clock uhr;

  Lueckenlauf(
      Laufsperre laufsperre,
      Lieferungen lieferungen,
      Befunde befunde,
      Messwerte messwerte,
      Ersatzwerte ersatzwerte,
      Ersatzwertbildung ersatzwertbildung,
      Importregeln regeln,
      ApplicationEventPublisher ereignisse,
      Clock uhr) {
    this.laufsperre = laufsperre;
    this.lieferungen = lieferungen;
    this.befunde = befunde;
    this.messwerte = messwerte;
    this.ersatzwerte = ersatzwerte;
    this.ersatzwertbildung = ersatzwertbildung;
    this.regeln = regeln;
    this.ereignisse = ereignisse;
    this.uhr = uhr;
  }

  @Transactional
  public boolean fuerMandant(String mandant) {
    if (!laufsperre.lueckenlauf(mandant)) {
      return false;
    }
    var jetzt = Instant.now(uhr);
    for (var abdeckung : lieferungen.abdeckung(mandant, jetzt.minus(regeln.lueckenFenster()))) {
      var zeitreihe = abdeckung.zeitreihe();
      var geschlossen =
          befunde.offen(zeitreihe.id(), LUECKE).stream()
              .filter(luecke ->
                  Lueckensuche.geschlossen(
                      new Zeitraum(luecke.beginn(), luecke.ende()), abdeckung.zeitraeume()))
              .toList();
      if (!geschlossen.isEmpty()) {
        befunde.schliessen(geschlossen.stream().map(OffenerBefund::id).toList(), jetzt);
        geschlossen.forEach(befund ->
            ereignisse.publishEvent(
                ereignis(
                    zeitreihe,
                    befund.id(),
                    befund.beginn(),
                    befund.ende(),
                    befund.anzahl(),
                    jetzt,
                    true)));
      }
      for (var luecke : Lueckensuche.luecken(abdeckung.zeitraeume())) {
        var befund = Plausibilisierung.luecke(luecke);
        var id = befunde.eroeffnen(new NeuerBefund(zeitreihe, Optional.empty(), befund, jetzt));
        if (id.isEmpty()) {
          continue;
        }
        ereignisse.publishEvent(
            ereignis(
                zeitreihe,
                id.get(),
                luecke.beginn(),
                luecke.ende(),
                befund.anzahl(),
                jetzt,
                false));
        ersatzwerte.anlegen(zeitreihe, id.get(), ersatz(zeitreihe, luecke), jetzt);
      }
    }
    return true;
  }

  private List<Ersatzwert> ersatz(Zeitreihe zeitreihe, Zeitraum luecke) {
    var davor =
        nachbar(
            zeitreihe,
            new Zeitraum(luecke.beginn().minus(Zeitraum.VIERTELSTUNDE), luecke.beginn()));
    var danach =
        nachbar(zeitreihe, new Zeitraum(luecke.ende(), luecke.ende().plus(Zeitraum.VIERTELSTUNDE)));
    var vergleichswerte = new HashMap<Instant, BigDecimal>();
    for (var wert : messwerte.aktuelle(zeitreihe.id(), Vergleichstag.bereich(luecke))) {
      vergleichswerte.put(wert.beginn(), wert.wert());
    }
    return ersatzwertbildung.bilden(luecke, davor, danach, vergleichswerte);
  }

  private Optional<BigDecimal> nachbar(Zeitreihe zeitreihe, Zeitraum viertelstunde) {
    return messwerte.aktuelle(zeitreihe.id(), viertelstunde).stream()
        .findFirst()
        .map(Viertelstundenwert::wert);
  }

  private static MesswertUnplausibel ereignis(
      Zeitreihe zeitreihe,
      long befund,
      Instant beginn,
      Instant ende,
      int anzahl,
      Instant jetzt,
      boolean geschlossen) {
    return new MesswertUnplausibel(
        UUID.randomUUID(),
        zeitreihe.schluessel().mandant(),
        befund,
        Optional.empty(),
        zeitreihe.schluessel().meldepunkt(),
        zeitreihe.schluessel().obis(),
        Plausibilitaetsregel.LUECKE,
        beginn,
        ende,
        anzahl,
        jetzt,
        geschlossen);
  }
}
