package de.dmnsoftware.mako.messwerte;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

public final class Testuhr extends Clock {

  private volatile Instant jetzt;

  public Testuhr(Instant jetzt) {
    this.jetzt = jetzt;
  }

  public void stellen(Instant zeitpunkt) {
    jetzt = zeitpunkt;
  }

  public void vorstellen(Duration dauer) {
    jetzt = jetzt.plus(dauer);
  }

  @Override
  public Instant instant() {
    return jetzt;
  }

  @Override
  public ZoneId getZone() {
    return ZoneOffset.UTC;
  }

  @Override
  public Clock withZone(ZoneId zone) {
    throw new UnsupportedOperationException("Testuhr läuft nur in UTC");
  }
}
