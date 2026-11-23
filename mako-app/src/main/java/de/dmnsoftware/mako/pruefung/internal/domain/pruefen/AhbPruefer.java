package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversion;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Pidangabe;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

public final class AhbPruefer {

  private final Formatversion version;
  private final Segment unb;
  private final Instant empfangenUm;
  private final Trennzeichen trennzeichen;

  public AhbPruefer(
      Formatversion version, Segment unb, Instant empfangenUm, Trennzeichen trennzeichen) {
    this.version = version;
    this.unb = unb;
    this.empfangenUm = empfangenUm;
    this.trennzeichen = trennzeichen;
  }

  public Ahbergebnis pruefe(String typ, Syntaxergebnis syntax) {
    return pruefe(typ, syntax, Pidangabe::empfaengerLieferant, Pruefzeit.UNBEGRENZT);
  }

  public Ahbergebnis pruefe(
      String typ, Syntaxergebnis syntax, Predicate<Pidangabe> anUns, Pruefzeit pruefzeit) {
    var regeln = version.regeln(typ).orElseThrow();
    var pruefer = new Schablonenpruefer(regeln, unb, empfangenUm, trennzeichen, pruefzeit);
    var baum = syntax.baum();
    var vorgang = regeln.struktur().vorgang();
    Set<Verstoss> kopf = new LinkedHashSet<>();
    List<NichtGeprueft> kopfOffen = new ArrayList<>();
    List<Vorfallergebnis> ergebnisse = new ArrayList<>();
    Set<Pruefidentifikator> kopfGeprueft = new LinkedHashSet<>();
    for (var vorfall : syntax.geschaeftsvorfaelle()) {
      var angabe =
          vorfall
              .pruefidentifikator()
              .filter(text -> text.matches("[0-9]{5}"))
              .map(Pruefidentifikator::aus)
              .flatMap(pid -> version.pruefidentifikatoren().angabe(typ, pid));
      if (angabe.isEmpty()) {
        continue;
      }
      var pid = angabe.get().pid();
      if (!anUns.test(angabe.get())) {
        ergebnisse.add(new Vorfallergebnis.NichtVerarbeitet(vorfall));
        continue;
      }
      var schablone = regeln.schablone(pid);
      if (schablone.isEmpty()) {
        ergebnisse.add(new Vorfallergebnis.OhneSchablone(vorfall));
        continue;
      }
      if (vorgang.isPresent() && kopfGeprueft.add(pid)) {
        var befund = pruefer.pruefe(schablone.get(), baum, baum.wurzel(), 0, Set.of(vorgang.get()));
        kopf.addAll(befund.verstoesse());
        kopfOffen.addAll(befund.nichtGeprueft());
      }
      ergebnisse.add(
          new Vorfallergebnis.Geprueft(
              vorfall,
              pruefer.pruefe(
                  schablone.get(), baum, vorfall.instanz(), vorfall.position(), Set.of())));
    }
    return new Ahbergebnis(new Pruefbefund(List.copyOf(kopf), kopfOffen), ergebnisse);
  }
}
