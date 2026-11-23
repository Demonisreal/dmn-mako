package archfixtures.beispiel.internal.domain;

import java.time.LocalDate;
import java.time.ZoneId;

public class DomainMitZeitzone {

  LocalDate heute() {
    return LocalDate.now(ZoneId.of("Europe/Berlin"));
  }
}
