package de.dmnsoftware.mako.wechsel;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

public final class VerstellbareUhr extends Clock {

  private final AtomicReference<Instant> jetzt;

  public VerstellbareUhr(Instant jetzt) {
    this.jetzt = new AtomicReference<>(jetzt);
  }

  public Instant stellen(Instant neu) {
    jetzt.set(neu);
    return neu;
  }

  @Override
  public ZoneId getZone() {
    return ZoneOffset.UTC;
  }

  @Override
  public Clock withZone(ZoneId zone) {
    return this;
  }

  @Override
  public Instant instant() {
    return jetzt.get();
  }
}
