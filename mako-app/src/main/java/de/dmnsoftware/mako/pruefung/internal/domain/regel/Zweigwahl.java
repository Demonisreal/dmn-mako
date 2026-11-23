package de.dmnsoftware.mako.pruefung.internal.domain.regel;

public sealed interface Zweigwahl {

  record GreiftNicht() implements Zweigwahl {}

  record Erfuellt(Zweig zweig) implements Zweigwahl {}

  record Verletzt(Zweig zweig, Anforderung anforderung) implements Zweigwahl {}

  record Offen() implements Zweigwahl {}
}
