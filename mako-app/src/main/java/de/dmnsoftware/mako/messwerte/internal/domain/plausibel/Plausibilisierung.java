package de.dmnsoftware.mako.messwerte.internal.domain.plausibel;

import static de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel.AUSREISSER;
import static de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel.KORREKTURGRUND_FEHLT;
import static de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel.NEGATIV;

import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Energiemenge;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Viertelstundenwert;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zaehlerstand;
import de.dmnsoftware.mako.messwerte.internal.domain.wert.Zeitraum;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

public final class Plausibilisierung {

  public static final Set<Plausibilitaetsregel> NACH_KORREKTUR_NEU =
      Set.of(NEGATIV, AUSREISSER, KORREKTURGRUND_FEHLT);

  private final Schwellen schwellen;

  public Plausibilisierung(Schwellen schwellen) {
    this.schwellen = schwellen;
  }

  public List<Befund> lastgang(long lieferung, List<Viertelstundenwert> werte) {
    return Stream.of(
            NegativerWert.imLastgang(lieferung, werte),
            Ausreisser.pruefen(lieferung, werte, schwellen))
        .flatMap(Optional::stream)
        .toList();
  }

  public List<Befund> energiemenge(
      long lieferung, Energiemenge menge, boolean anMarktlokation, boolean korrekturenergiemenge) {
    if (!anMarktlokation || korrekturenergiemenge) {
      return List.of();
    }
    return NegativerWert.inDerEnergiemenge(lieferung, menge).stream().toList();
  }

  public List<Befund> zaehlerstand(long lieferung, Zaehlerstand neu, List<Vorwert> vorwerte) {
    return Stream.of(
            Ruecklauf.pruefen(lieferung, neu, vorwerte.stream().findFirst()),
            Verbrauchssprung.pruefen(lieferung, neu, vorwerte, schwellen))
        .flatMap(Optional::stream)
        .toList();
  }

  public static Optional<Befund> korrekturgrundFehlt(long lieferung, List<Instant> beginne) {
    return viertelstunden(KORREKTURGRUND_FEHLT, lieferung, beginne);
  }

  public static Optional<Befund> versionNachtraeglichUnzulaessig(
      long lieferung, List<Instant> beginne) {
    return viertelstunden(
        Plausibilitaetsregel.VERSION_NACHTRAEGLICH_UNZULAESSIG, lieferung, beginne);
  }

  public static Befund luecke(Zeitraum luecke) {
    return new Befund(
        Plausibilitaetsregel.LUECKE,
        luecke.beginn(),
        luecke.ende(),
        luecke.viertelstunden(),
        Map.of(),
        List.of());
  }

  public static List<OffenerBefund> nachKorrektur(
      Collection<OffenerBefund> offen, Zeitraum bereich) {
    return offen.stream()
        .filter(befund -> NACH_KORREKTUR_NEU.contains(befund.regel()))
        .filter(befund -> !befund.beginn().isBefore(bereich.beginn()))
        .filter(befund -> befund.beginn().isBefore(bereich.ende()))
        .toList();
  }

  public static List<OffenerBefund> nachStorno(Collection<OffenerBefund> offen, long lieferung) {
    return offen.stream().filter(befund -> befund.lieferungen().contains(lieferung)).toList();
  }

  private static Optional<Befund> viertelstunden(
      Plausibilitaetsregel regel, long lieferung, List<Instant> beginne) {
    if (beginne.isEmpty()) {
      return Optional.empty();
    }
    var sortiert = beginne.stream().sorted().toList();
    return Optional.of(
        new Befund(
            regel,
            sortiert.getFirst(),
            sortiert.getLast().plus(Zeitraum.VIERTELSTUNDE),
            sortiert.size(),
            Map.of(),
            List.of(lieferung)));
  }
}
