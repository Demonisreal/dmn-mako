package de.dmnsoftware.mako.prozesse.internal.domain.vorgang;

import static de.dmnsoftware.mako.prozesse.internal.domain.klaerung.Klaerungsgrund.UNERWARTETE_NACHRICHT;

import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion.KlaerungMelden;
import java.util.List;

public sealed interface Uebergang<S extends Enum<S>> {

  List<Aktion> aktionen();

  S nach(S von);

  record Weiter<S extends Enum<S>>(S zustand, List<Aktion> aktionen) implements Uebergang<S> {

    public Weiter {
      aktionen = List.copyOf(aktionen);
    }

    @Override
    public S nach(S von) {
      return zustand;
    }
  }

  record Selbst<S extends Enum<S>>(List<Aktion> aktionen) implements Uebergang<S> {

    public Selbst {
      aktionen = List.copyOf(aktionen);
    }

    @Override
    public S nach(S von) {
      return von;
    }
  }

  record Verboten<S extends Enum<S>>() implements Uebergang<S> {

    @Override
    public List<Aktion> aktionen() {
      return List.of(new KlaerungMelden(UNERWARTETE_NACHRICHT));
    }

    @Override
    public S nach(S von) {
      return von;
    }
  }
}
