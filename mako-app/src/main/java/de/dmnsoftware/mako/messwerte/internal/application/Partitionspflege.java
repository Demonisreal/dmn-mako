package de.dmnsoftware.mako.messwerte.internal.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class Partitionspflege {

  private static final Logger log = LoggerFactory.getLogger(Partitionspflege.class);
  private static final ZoneId DEUTSCHE_ZEIT = ZoneId.of("Europe/Berlin");

  private final Partitionen partitionen;
  private final TransactionTemplate eigeneTransaktion;
  private final Importregeln regeln;
  private final Clock uhr;
  private volatile Set<YearMonth> bekannt = Set.of();

  Partitionspflege(
      Partitionen partitionen,
      PlatformTransactionManager transaktionen,
      Importregeln regeln,
      Clock uhr) {
    this.partitionen = partitionen;
    this.eigeneTransaktion = new TransactionTemplate(transaktionen);
    this.eigeneTransaktion.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    this.regeln = regeln;
    this.uhr = uhr;
  }

  public int pflegen() {
    var heute = heute();
    var angelegt =
        eigeneTransaktion.execute(status ->
            partitionen.anlegen(
                heute.minus(regeln.partitionenZurueck()), heute.plus(regeln.partitionenVoraus())));
    bekannt = Set.copyOf(partitionen.vorhanden());
    return angelegt;
  }

  public void anstossen() {
    try {
      pflegen();
    } catch (PessimisticLockingFailureException e) {
      log.warn(
          "Partitionen nicht angelegt, eine andere Instanz hält die Sperre: {}", e.getMessage());
    }
  }

  public boolean imFenster(YearMonth monat) {
    var heute = heute();
    return !monat.isBefore(YearMonth.from(heute.minus(regeln.partitionenZurueck())))
        && !monat.isAfter(YearMonth.from(heute.plus(regeln.partitionenVoraus())));
  }

  public boolean vorhanden(YearMonth monat) {
    if (!bekannt.contains(monat)) {
      bekannt = Set.copyOf(partitionen.vorhanden());
    }
    return bekannt.contains(monat);
  }

  private LocalDate heute() {
    return LocalDate.ofInstant(Instant.now(uhr), DEUTSCHE_ZEIT);
  }
}
