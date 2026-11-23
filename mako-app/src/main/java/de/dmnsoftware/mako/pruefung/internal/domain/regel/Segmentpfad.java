package de.dmnsoftware.mako.pruefung.internal.domain.regel;

import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Gruppeninstanz;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentmuster;
import de.dmnsoftware.mako.pruefung.internal.domain.struktur.Segmentvorkommen;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public record Segmentpfad(Optional<String> gruppe, List<Segmentmuster> muster) {

  private static final Pattern GRUPPE = Pattern.compile("SG[0-9]{1,2}");
  private static final Pattern SCHRITT =
      Pattern.compile("SG[0-9]{1,2}/|[A-Z]{3}\\+|[0-9]{4}(#[1-9])?$");

  public Segmentpfad {
    muster = List.copyOf(muster);
    if (muster.isEmpty()) {
      throw new IllegalArgumentException("Segmentpfad ohne Segment");
    }
  }

  public static Segmentpfad aus(String text) {
    var teile = schritte(text);
    boolean mitGruppe = GRUPPE.matcher(teile.getFirst()).matches();
    return new Segmentpfad(
        mitGruppe ? Optional.of(teile.getFirst()) : Optional.empty(),
        teile.stream().skip(mitGruppe ? 1 : 0).map(Segmentmuster::aus).toList());
  }

  static List<String> schritte(String text) {
    List<String> schritte = new ArrayList<>();
    int beginn = 0;
    for (int i = text.indexOf('/'); i >= 0; i = text.indexOf('/', i + 1)) {
      if (SCHRITT.matcher(text).region(i + 1, text.length()).lookingAt()) {
        schritte.add(text.substring(beginn, i));
        beginn = i + 1;
      }
    }
    schritte.add(text.substring(beginn));
    return schritte;
  }

  public Segmentmuster ziel() {
    return muster.getLast();
  }

  public Stream<Segmentvorkommen> in(Gruppeninstanz bereich) {
    return bereich.treffer(this, this::suche).stream();
  }

  private List<Segmentvorkommen> suche(Gruppeninstanz bereich) {
    return bereich
        .mitNachfahren()
        .filter(instanz -> gruppe.map(instanz.name()::equals).orElse(true))
        .filter(instanz ->
            muster.subList(0, muster.size() - 1).stream()
                .allMatch(merkmal ->
                    instanz.segmente().stream()
                        .anyMatch(vorkommen -> merkmal.passt(vorkommen.segment()))))
        .flatMap(instanz ->
            (gruppe.isPresent() ? instanz.alleSegmente() : instanz.segmente().stream())
                .filter(vorkommen -> ziel().passt(vorkommen.segment())))
        .toList();
  }
}
