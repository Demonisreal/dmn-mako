package de.dmnsoftware.mako.messwerte.internal.adapter.batch;

import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.nachricht.Mscons;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.syntax.EdifactLesefehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import de.dmnsoftware.mako.edifact.api.Nachrichten;
import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import de.dmnsoftware.mako.messwerte.internal.application.Posten;
import de.dmnsoftware.mako.messwerte.internal.application.Postenlesung;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Leseergebnis;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Lieferungsleser;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class LieferungsLeser implements ItemProcessor<Posten, Postenlesung> {

  private final Nachrichten nachrichten;
  private final Lieferungsleser lieferungsleser;
  private final TransactionTemplate savepoint;
  private final Nachrichtenleser leser = new Nachrichtenleser(Trennzeichen.STANDARD);

  LieferungsLeser(
      Nachrichten nachrichten,
      Lieferungsleser lieferungsleser,
      PlatformTransactionManager transaktionen) {
    this.nachrichten = nachrichten;
    this.lieferungsleser = lieferungsleser;
    this.savepoint = new TransactionTemplate(transaktionen);
    this.savepoint.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
  }

  @Override
  public Postenlesung process(Posten posten) {
    try {
      Nachrichtenrohling rohling =
          savepoint.execute(status -> nachrichten.rohling(posten.mandant(), posten.nachricht()));
      return new Postenlesung(posten, lesen(posten, rohling));
    } catch (DataAccessException | EdifactLesefehler fehler) {
      return new Postenlesung(
          posten, new Leseergebnis.Unverwertbar(Abweisungsgrund.TECHNISCH, fehler.getMessage()));
    } catch (RuntimeException fehler) {
      return Postenlesung.programmfehler(posten, fehler);
    }
  }

  private Leseergebnis lesen(Posten posten, Nachrichtenrohling rohling) {
    try {
      return leser.lesen(rohling) instanceof Mscons mscons
          ? lieferungsleser.lesen(
              mscons, posten.mandant(), posten.nachricht(), posten.interchange())
          : new Leseergebnis.Unverwertbar(Abweisungsgrund.UNVERWERTBAR, "keine MSCONS");
    } catch (EdifactSyntaxFehler | IllegalArgumentException fehler) {
      return new Leseergebnis.Unverwertbar(Abweisungsgrund.UNVERWERTBAR, fehler.getMessage());
    }
  }
}
