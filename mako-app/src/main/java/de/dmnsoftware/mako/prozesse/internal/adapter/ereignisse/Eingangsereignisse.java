package de.dmnsoftware.mako.prozesse.internal.adapter.ereignisse;

import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.internal.application.NachrichtVerarbeiten;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class Eingangsereignisse {

  private final NachrichtVerarbeiten verarbeiten;

  Eingangsereignisse(NachrichtVerarbeiten verarbeiten) {
    this.verarbeiten = verarbeiten;
  }

  @Async
  @TransactionalEventListener
  @Retryable(includes = OptimisticLockingFailureException.class, maxRetries = 3, delay = 50)
  void geprueft(NachrichtGeprueft geprueft) {
    Mandantenkontext.mit(geprueft.mandant(), () -> verarbeiten.verarbeiten(geprueft));
  }
}
