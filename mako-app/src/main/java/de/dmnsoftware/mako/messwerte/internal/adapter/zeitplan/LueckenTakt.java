package de.dmnsoftware.mako.messwerte.internal.adapter.zeitplan;

import de.dmnsoftware.mako.messwerte.internal.application.Lueckenlauf;
import de.dmnsoftware.mako.messwerte.internal.application.Zeitreihen;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnBooleanProperty("mako.messwerte.takte.aktiv")
class LueckenTakt {

  private final Zeitreihen zeitreihen;
  private final Lueckenlauf lueckenlauf;

  LueckenTakt(Zeitreihen zeitreihen, Lueckenlauf lueckenlauf) {
    this.zeitreihen = zeitreihen;
    this.lueckenlauf = lueckenlauf;
  }

  @Scheduled(cron = "0 0 12 * * *", zone = "Europe/Berlin")
  void suchen() {
    zeitreihen.mandanten().forEach(lueckenlauf::fuerMandant);
  }
}
