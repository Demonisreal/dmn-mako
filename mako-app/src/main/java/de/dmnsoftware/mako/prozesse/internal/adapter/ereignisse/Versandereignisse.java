package de.dmnsoftware.mako.prozesse.internal.adapter.ereignisse;

import de.dmnsoftware.mako.edifact.api.ContrlEmpfangen;
import de.dmnsoftware.mako.edifact.api.NachrichtVersendet;
import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.internal.application.VersandVerbuchen;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class Versandereignisse {

  private final VersandVerbuchen verbuchen;

  Versandereignisse(VersandVerbuchen verbuchen) {
    this.verbuchen = verbuchen;
  }

  @Async
  @TransactionalEventListener
  @Retryable(includes = OptimisticLockingFailureException.class, maxRetries = 3, delay = 50)
  void versendet(NachrichtVersendet versendet) {
    Mandantenkontext.mit(versendet.mandant(), () -> verbuchen.versendet(versendet));
  }

  @Async
  @TransactionalEventListener
  @Retryable(includes = OptimisticLockingFailureException.class, maxRetries = 3, delay = 50)
  void contrl(ContrlEmpfangen contrl) {
    Mandantenkontext.mit(contrl.mandant(), () -> verbuchen.contrl(contrl));
  }
}
