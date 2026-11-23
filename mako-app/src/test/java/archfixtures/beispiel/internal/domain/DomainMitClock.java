package archfixtures.beispiel.internal.domain;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

public class DomainMitClock {

  private final Clock uhr;

  DomainMitClock(Clock uhr) {
    this.uhr = uhr;
  }

  Instant jetzt() {
    return Instant.now(uhr);
  }

  LocalDate heute() {
    return LocalDate.now(uhr);
  }
}
