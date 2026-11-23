package de.dmnsoftware.mako.messwerte.internal.adapter.batch;

import de.dmnsoftware.mako.messwerte.internal.adapter.Messwerteinstellungen;
import de.dmnsoftware.mako.messwerte.internal.application.Importposten;
import de.dmnsoftware.mako.messwerte.internal.application.Posten;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.batch.infrastructure.item.ItemReader;
import org.springframework.batch.infrastructure.item.ItemStream;
import org.springframework.stereotype.Component;

@Component
class PostenLeser implements ItemReader<Posten>, ItemStream {

  private final Importposten importposten;
  private final int chunk;
  private final Clock uhr;
  private final Deque<Posten> puffer = new ArrayDeque<>();
  private boolean erschoepft;

  PostenLeser(Importposten importposten, Messwerteinstellungen einstellungen, Clock uhr) {
    this.importposten = importposten;
    this.chunk = einstellungen.importlauf().chunk();
    this.uhr = uhr;
  }

  @Override
  public void open(ExecutionContext kontext) {
    puffer.clear();
    erschoepft = false;
  }

  @Override
  public Posten read() {
    if (puffer.isEmpty() && !erschoepft) {
      var beansprucht = importposten.beanspruchen(Instant.now(uhr), chunk);
      erschoepft = beansprucht.size() < chunk;
      puffer.addAll(beansprucht);
    }
    return puffer.poll();
  }
}
