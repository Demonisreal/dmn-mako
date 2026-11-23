package archfixtures.kern;

import java.time.Clock;
import java.time.Instant;

public class KernMitClock {

  Instant jetzt(Clock clock) {
    return Instant.now(clock);
  }
}
