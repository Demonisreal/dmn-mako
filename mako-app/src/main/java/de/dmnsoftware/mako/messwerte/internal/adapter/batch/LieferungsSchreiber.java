package de.dmnsoftware.mako.messwerte.internal.adapter.batch;

import de.dmnsoftware.mako.messwerte.internal.application.Lieferungen;
import de.dmnsoftware.mako.messwerte.internal.application.Lieferungsverarbeitung;
import de.dmnsoftware.mako.messwerte.internal.application.NeueZeitreihe;
import de.dmnsoftware.mako.messwerte.internal.application.Postenlesung;
import de.dmnsoftware.mako.messwerte.internal.application.Zeitreihe;
import de.dmnsoftware.mako.messwerte.internal.application.Zeitreihen;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Leseergebnis;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Lieferung;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Lieferungsteil;
import de.dmnsoftware.mako.messwerte.internal.domain.lieferung.Zeitreihenschluessel;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class LieferungsSchreiber implements ItemWriter<Postenlesung> {

  private final Zeitreihen zeitreihen;
  private final Lieferungen lieferungen;
  private final Lieferungsverarbeitung verarbeitung;
  private final TransactionTemplate savepoint;
  private final ApplicationEventPublisher ereignisse;
  private final Clock uhr;

  LieferungsSchreiber(
      Zeitreihen zeitreihen,
      Lieferungen lieferungen,
      Lieferungsverarbeitung verarbeitung,
      PlatformTransactionManager transaktionen,
      ApplicationEventPublisher ereignisse,
      Clock uhr) {
    this.zeitreihen = zeitreihen;
    this.lieferungen = lieferungen;
    this.verarbeitung = verarbeitung;
    this.savepoint = new TransactionTemplate(transaktionen);
    this.savepoint.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
    this.ereignisse = ereignisse;
    this.uhr = uhr;
  }

  @Override
  public void write(Chunk<? extends Postenlesung> chunk) {
    var gesperrt = sperren(chunk);
    for (var lesung : chunk) {
      List<Object> veroeffentlichen;
      try {
        veroeffentlichen =
            savepoint.execute(status -> {
              lesung
                  .programmfehler()
                  .ifPresent(fehler -> {
                    throw fehler;
                  });
              return verarbeitung.verarbeite(lesung, gesperrt);
            });
      } catch (RuntimeException ausnahme) {
        veroeffentlichen = verarbeitung.fehlschlag(lesung.posten(), ausnahme);
      }
      veroeffentlichen.forEach(ereignisse::publishEvent);
    }
  }

  private HashMap<Zeitreihenschluessel, Zeitreihe> sperren(Chunk<? extends Postenlesung> chunk) {
    var neue = new ArrayList<NeueZeitreihe>();
    var ids = new HashSet<Long>();
    for (var lesung : chunk) {
      if (!(lesung.lesung() instanceof Leseergebnis.Gelesen gelesen)) {
        continue;
      }
      if (gelesen.lieferung() instanceof Lieferung.Stornolieferung storno) {
        var kopf = storno.kopf();
        lieferungen
            .zumDokument(kopf.mandant(), kopf.absender(), storno.stornierteDokumentennummer())
            .ifPresent(original -> ids.addAll(original.zeitreihen()));
      } else {
        teile(gelesen.lieferung())
            .forEach(teil -> neue.add(new NeueZeitreihe(teil.schluessel(), teil.einheit())));
      }
    }
    zeitreihen.anlegen(neue, Instant.now(uhr)).forEach(zeitreihe -> ids.add(zeitreihe.id()));
    var gesperrt = new HashMap<Zeitreihenschluessel, Zeitreihe>();
    zeitreihen.sperren(ids).forEach(zeitreihe -> gesperrt.put(zeitreihe.schluessel(), zeitreihe));
    return gesperrt;
  }

  private static List<? extends Lieferungsteil<?>> teile(Lieferung lieferung) {
    return switch (lieferung) {
      case Lieferung.Lastganglieferung lastgang -> lastgang.teile();
      case Lieferung.Zaehlerstandslieferung staende -> staende.teile();
      case Lieferung.Energiemengenlieferung mengen -> mengen.teile();
      case Lieferung.Stornolieferung _ -> List.of();
    };
  }
}
