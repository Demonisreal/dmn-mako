package de.dmnsoftware.mako.messwerte.internal.adapter.zeitplan;

import de.dmnsoftware.mako.messwerte.internal.adapter.batch.Importlauf;
import de.dmnsoftware.mako.messwerte.internal.application.Importposten;
import java.time.Clock;
import java.time.Instant;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnBooleanProperty("mako.messwerte.takte.aktiv")
class ImportTakt {

  private final Importposten importposten;
  private final Importlauf importlauf;
  private final Clock uhr;

  ImportTakt(Importposten importposten, Importlauf importlauf, Clock uhr) {
    this.importposten = importposten;
    this.importlauf = importlauf;
    this.uhr = uhr;
  }

  @Scheduled(fixedRateString = "${mako.messwerte.takte.import}")
  void importieren() {
    if (importlauf.laeuft() || !importposten.faellig(Instant.now(uhr))) {
      return;
    }
    importlauf.starten();
  }
}
