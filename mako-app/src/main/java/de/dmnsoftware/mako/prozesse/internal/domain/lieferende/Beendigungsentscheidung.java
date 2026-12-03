package de.dmnsoftware.mako.prozesse.internal.domain.lieferende;

import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristenrechner;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristergebnis.Faellig;
import java.time.LocalDate;

public sealed interface Beendigungsentscheidung {

  String code();

  record Zustimmung(String code, LocalDate zuordnungsende) implements Beendigungsentscheidung {}

  record Widerspruch(String code) implements Beendigungsentscheidung {}

  static Beendigungsentscheidung treffen(Beendigungsanfrage anfrage, Fristenrechner rechner) {
    if (rechner.anfrageBeendigung(anfrage.uebertragungstagAnmeldung()) instanceof Faellig frist
        && anfrage.eingegangenUm().isAfter(frist.faelligUm())) {
      return new Widerspruch("A43");
    }
    if (anfrage
        .vertragsbindungBis()
        .filter(bis -> !bis.isBefore(anfrage.zuordnungsbeginn()))
        .isPresent()) {
      return new Widerspruch("A35");
    }
    return new Zustimmung("A36", anfrage.zuordnungsbeginn());
  }
}
