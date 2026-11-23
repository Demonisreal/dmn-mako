package de.dmnsoftware.mako.messwerte.internal.adapter.zeitplan;

import de.dmnsoftware.mako.messwerte.internal.application.Partitionspflege;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnBooleanProperty("mako.messwerte.takte.aktiv")
class PartitionsTakt {

  private final Partitionspflege partitionspflege;

  PartitionsTakt(Partitionspflege partitionspflege) {
    this.partitionspflege = partitionspflege;
  }

  @EventListener(ApplicationReadyEvent.class)
  @Scheduled(cron = "0 0 3 * * *", zone = "Europe/Berlin")
  void pflegen() {
    partitionspflege.anstossen();
  }
}
