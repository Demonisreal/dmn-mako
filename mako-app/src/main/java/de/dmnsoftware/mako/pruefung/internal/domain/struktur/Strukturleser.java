package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.syntax.GelesenesSegment;
import de.dmnsoftware.edifact.syntax.Segment;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;

public final class Strukturleser {

  private final Migstruktur struktur;
  private final Set<String> bevorzugt;

  public Strukturleser(Migstruktur struktur) {
    this(struktur, Set.of());
  }

  public static final int HOECHSTENS_BEFUNDE = 99;

  public Strukturleser(Migstruktur struktur, Set<String> bevorzugt) {
    this.struktur = struktur;
    this.bevorzugt = Set.copyOf(bevorzugt);
  }

  public Segmentbaum lies(Nachrichtenrohling rohling) {
    var lauf = new Lauf(new Gruppeninstanz(struktur.wurzel(), null), bevorzugt);
    lauf.lies(rohling.unh(), 1);
    int position = 2;
    for (var gelesen : rohling.segmente()) {
      lauf.lies(gelesen, position++);
    }
    lauf.schliesseAlle();
    return new Segmentbaum(struktur, lauf.wurzel, lauf.befunde);
  }

  private static final class Rahmen {

    private final Gruppeninstanz instanz;
    private final List<Strukturelement> inhalt;
    private final int[] blockbeginn;
    private final int[] anzahl;
    private final int erstes;
    private int block;
    private int letzte;

    private final Set<String> bevorzugt;

    Rahmen(Gruppeninstanz instanz, int erstes, Set<String> bevorzugt) {
      this.bevorzugt = bevorzugt;
      this.instanz = instanz;
      this.inhalt = instanz.definition().inhalt();
      this.blockbeginn = new int[inhalt.size()];
      this.anzahl = new int[inhalt.size()];
      this.erstes = erstes;
      for (int i = 1; i < inhalt.size(); i++) {
        blockbeginn[i] =
            blockkennung(inhalt.get(i)).equals(blockkennung(inhalt.get(i - 1)))
                ? blockbeginn[i - 1]
                : i;
      }
    }

    int suche(Segment segment) {
      int treffer = -1;
      for (int i = Math.max(erstes, block); i < inhalt.size(); i++) {
        if (inhalt.get(i).ausloeser().passt(segment)) {
          if (bevorzugt.contains(inhalt.get(i).ausloeser().nr())) {
            return i;
          }
          if (treffer < 0) {
            treffer = i;
          } else if (blockbeginn[i] != blockbeginn[treffer]) {
            return treffer;
          }
        }
      }
      return treffer;
    }

    private static String blockkennung(Strukturelement element) {
      return switch (element) {
        case Segmentdefinition segment -> "S" + segment.tag();
        case Gruppendefinition gruppe -> "G" + gruppe.name();
      };
    }
  }

  private static final class Lauf {

    private final Gruppeninstanz wurzel;
    private final Deque<Rahmen> rahmen = new ArrayDeque<>();
    private final List<Strukturbefund> befunde = new ArrayList<>();

    private final Set<String> bevorzugt;

    private void melde(Strukturbefund befund) {
      if (befunde.size() < HOECHSTENS_BEFUNDE) {
        befunde.add(befund);
      }
    }

    Lauf(Gruppeninstanz wurzel, Set<String> bevorzugt) {
      this.wurzel = wurzel;
      this.bevorzugt = bevorzugt;
      rahmen.push(new Rahmen(wurzel, 0, bevorzugt));
    }

    void lies(GelesenesSegment gelesen, int position) {
      int tiefe = 0;
      int treffer = -1;
      for (var kandidat : rahmen) {
        treffer = kandidat.suche(gelesen.segment());
        if (treffer >= 0) {
          break;
        }
        tiefe++;
      }
      if (treffer < 0) {
        melde(
            new Strukturbefund(
                Strukturfehler.SEGMENT_NICHT_ERLAUBT, position, gelesen.segment().tag(), 0, 0));
        return;
      }
      for (int i = 0; i < tiefe; i++) {
        schliesse(rahmen.pop());
      }
      var aktuell = rahmen.peek();
      aktuell.anzahl[treffer]++;
      aktuell.block = aktuell.blockbeginn[treffer];
      switch (aktuell.inhalt.get(treffer)) {
        case Segmentdefinition segment -> {
          var vorkommen = new Segmentvorkommen(segment, gelesen, position);
          aktuell.instanz.fuegeHinzu(vorkommen);
          aktuell.letzte = position;
          if (aktuell.anzahl[treffer] > segment.maxWdh()) {
            melde(Strukturbefund.imSegment(Strukturfehler.SEGMENT_ZU_OFT, vorkommen));
          }
          pruefeElemente(vorkommen);
        }
        case Gruppendefinition gruppe -> {
          var instanz = aktuell.instanz.neueGruppe(gruppe);
          var vorkommen = new Segmentvorkommen(gruppe.ausloeser(), gelesen, position);
          instanz.fuegeHinzu(vorkommen);
          if (aktuell.anzahl[treffer] > gruppe.maxWdh()) {
            melde(Strukturbefund.imSegment(Strukturfehler.GRUPPE_ZU_OFT, vorkommen));
          }
          var neu = new Rahmen(instanz, 1, bevorzugt);
          neu.anzahl[0] = 1;
          neu.letzte = position;
          aktuell.letzte = position;
          rahmen.push(neu);
          pruefeElemente(vorkommen);
        }
      }
    }

    void schliesseAlle() {
      while (!rahmen.isEmpty()) {
        schliesse(rahmen.pop());
      }
    }

    private void schliesse(Rahmen geschlossen) {
      for (int i = 0; i < geschlossen.inhalt.size(); i++) {
        var element = geschlossen.inhalt.get(i);
        if (element.status().pflicht()
            && geschlossen.anzahl[i] == 0
            && !element.ausloeser().tag().equals("UNT")) {
          melde(
              new Strukturbefund(
                  Strukturfehler.SEGMENT_FEHLT,
                  geschlossen.letzte,
                  element.ausloeser().tag(),
                  0,
                  0));
        }
      }
      if (!rahmen.isEmpty()) {
        rahmen.peek().letzte = Math.max(rahmen.peek().letzte, geschlossen.letzte);
      }
    }

    private void pruefeElemente(Segmentvorkommen vorkommen) {
      for (var element : vorkommen.definition().elemente()) {
        var wert = vorkommen.segment().komponente(element.element(), element.komponente());
        if (wert.isEmpty()) {
          if (element.status().pflicht()) {
            melde(Strukturbefund.imElement(Strukturfehler.ELEMENT_FEHLT, vorkommen, element));
          }
          continue;
        }
        element
            .format()
            .flatMap(format -> format.pruefe(wert))
            .ifPresent(fehler -> melde(Strukturbefund.imElement(fehler, vorkommen, element)));
        if (element.status().pflicht()
            && !element.wertevorrat().isEmpty()
            && !element.wertevorrat().contains(wert)) {
          melde(Strukturbefund.imElement(Strukturfehler.WERT_NICHT_ERLAUBT, vorkommen, element));
        }
      }
    }
  }
}
