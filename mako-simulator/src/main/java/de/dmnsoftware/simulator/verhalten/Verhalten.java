package de.dmnsoftware.simulator.verhalten;

public final class Verhalten {

  private volatile Aperakmodus aperak;

  private volatile Antwortmodus anmeldung;

  private volatile Altlieferantmodus altlieferant;

  private volatile Widerspruchsmodus widerspruch = Widerspruchsmodus.BEACHTEN;

  public Verhalten(Aperakmodus aperak, Antwortmodus anmeldung, Altlieferantmodus altlieferant) {
    this.aperak = aperak;
    this.anmeldung = anmeldung;
    this.altlieferant = altlieferant;
  }

  public Aperakmodus aperak() {
    return aperak;
  }

  public Antwortmodus anmeldung() {
    return anmeldung;
  }

  public Altlieferantmodus altlieferant() {
    return altlieferant;
  }

  public Widerspruchsmodus widerspruch() {
    return widerspruch;
  }

  public void umschalten(Aperakmodus aperak) {
    this.aperak = aperak;
  }

  public void umschalten(Antwortmodus anmeldung) {
    this.anmeldung = anmeldung;
  }

  public void umschalten(Altlieferantmodus altlieferant) {
    this.altlieferant = altlieferant;
  }

  public void umschalten(Widerspruchsmodus widerspruch) {
    this.widerspruch = widerspruch;
  }
}
