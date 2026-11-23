package archfixtures.beispiel.internal.adapter;

import org.springframework.modulith.events.core.TargetEventPublication;

public class AdapterMitEventInterna {

  boolean abgeschlossen(TargetEventPublication publikation) {
    return publikation.isCompleted();
  }
}
