package de.dmnsoftware.simulator.verhalten;

import java.time.Duration;

public sealed interface Antwortmodus {

  record Normal() implements Antwortmodus {}

  record Ablehnen(Ablehnungscode code) implements Antwortmodus {}

  record Verspaetet(Duration nach) implements Antwortmodus {}

  record Schweigen() implements Antwortmodus {}

  record Kaputt(Kaputtart art) implements Antwortmodus {}
}
