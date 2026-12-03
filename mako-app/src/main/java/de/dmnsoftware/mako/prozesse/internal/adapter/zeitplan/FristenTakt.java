package de.dmnsoftware.mako.prozesse.internal.adapter.zeitplan;

import de.dmnsoftware.mako.prozesse.internal.application.Fristenlauf;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class FristenTakt {

  private final Fristenlauf lauf;

  FristenTakt(Fristenlauf lauf) {
    this.lauf = lauf;
  }

  @Scheduled(initialDelayString = "${mako.fristen.takt}", fixedDelayString = "${mako.fristen.takt}")
  void ausloesen() {
    lauf.durchlaufen();
  }
}
