package de.dmnsoftware.mako.prozesse;

import static de.dmnsoftware.mako.prozesse.Prozessumgebung.MANDANT;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.anmeldung;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.neueMalo;
import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.internal.application.FristBearbeiten;
import de.dmnsoftware.mako.prozesse.internal.application.Fristenlauf;
import de.dmnsoftware.mako.prozesse.internal.application.Fristensuche;
import de.dmnsoftware.mako.prozesse.internal.application.LieferbeginnAnlegen;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.support.TransactionTemplate;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@Import(Prozessattrappen.class)
class FristenSperreIT {

  private final LieferbeginnAnlegen anlegen;
  private final FristBearbeiten bearbeiten;
  private final Fristenlauf lauf;
  private final JdbcClient jdbc;
  private final TransactionTemplate transaktion;
  private final Fristensuche suche;

  @Autowired
  FristenSperreIT(
      LieferbeginnAnlegen anlegen,
      FristBearbeiten bearbeiten,
      Fristenlauf lauf,
      JdbcClient jdbc,
      TransactionTemplate transaktion,
      Fristensuche suche) {
    this.anlegen = anlegen;
    this.bearbeiten = bearbeiten;
    this.lauf = lauf;
    this.jdbc = jdbc;
    this.transaktion = transaktion;
    this.suche = suche;
  }

  @Test
  void gesperrteFristUeberspringtDieZweiteInstanz() throws Exception {
    var frist = versandfrist(neuerVorgang());
    var spaeter = Instant.now().plus(Duration.ofHours(1));
    var gesperrt = new CountDownLatch(1);
    var freigeben = new CountDownLatch(1);

    var halter =
        CompletableFuture.runAsync(
            () ->
                transaktion.executeWithoutResult(_ -> {
                  jdbc.sql("select id from prozesse.frist where id = :id for update")
                      .param("id", frist)
                      .query(UUID.class)
                      .single();
                  gesperrt.countDown();
                  try {
                    freigeben.await(10, TimeUnit.SECONDS);
                  } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                  }
                }),
            Thread::startVirtualThread);
    assertThat(gesperrt.await(10, TimeUnit.SECONDS)).isTrue();

    var waehrendGesperrt =
        CompletableFuture.supplyAsync(
                () -> Mandantenkontext.mit(MANDANT, () -> bearbeiten.bearbeite(frist, spaeter)),
                Thread::startVirtualThread)
            .get(10, TimeUnit.SECONDS);
    freigeben.countDown();
    halter.get(10, TimeUnit.SECONDS);

    assertThat(waehrendGesperrt).isFalse();
    assertThat(status(frist)).isEqualTo("OFFEN");
    assertThat(Mandantenkontext.mit(MANDANT, () -> bearbeiten.bearbeite(frist, spaeter))).isTrue();
    assertThat(status(frist)).isEqualTo("ABGELAUFEN");
    assertThat(Mandantenkontext.mit(MANDANT, () -> bearbeiten.bearbeite(frist, spaeter))).isFalse();
  }

  @Test
  void zweiGleichzeitigeLaeufeBearbeitenJedeFristEinmal() throws Exception {
    var vorgang = neuerVorgang();
    var frist = versandfrist(vorgang);
    jdbc.sql("update prozesse.frist set faellig_um = now() - interval '1 minute' where id = :id")
        .param("id", frist)
        .update();
    var start = new CountDownLatch(1);

    var erster =
        CompletableFuture.supplyAsync(() -> warteUndLaufe(start), Thread::startVirtualThread);
    var zweiter =
        CompletableFuture.supplyAsync(() -> warteUndLaufe(start), Thread::startVirtualThread);
    start.countDown();
    erster.get(20, TimeUnit.SECONDS);
    zweiter.get(20, TimeUnit.SECONDS);

    assertThat(status(frist)).isEqualTo("ABGELAUFEN");
    assertThat(
            jdbc.sql(
                    "select count(*) from prozesse.vorgang_schritt where vorgang_id = :vorgang"
                        + " and ereignis = 'FRIST_VERSAND'")
                .param("vorgang", vorgang)
                .query(Long.class)
                .single())
        .isEqualTo(1);
  }

  @Test
  void zurueckgestellteUndGeparkteFristenFindetDieSucheNicht() {
    var frist = versandfrist(neuerVorgang());
    var jetzt = Instant.now();
    jdbc.sql("update prozesse.frist set faellig_um = :vorher where id = :id")
        .param("vorher", Timestamp.from(jetzt.minus(Duration.ofMinutes(1))))
        .param("id", frist)
        .update();

    Mandantenkontext.mit(
        MANDANT,
        () ->
            bearbeiten.zurueckstellen(
                frist, 1, Optional.of(jetzt.plus(Duration.ofMinutes(1))), jetzt));

    assertThat(trefferBei(jetzt)).doesNotContain(frist);
    assertThat(suche.faellig(jetzt.plus(Duration.ofMinutes(2)), 1000))
        .filteredOn(treffer -> treffer.frist().equals(frist))
        .singleElement()
        .extracting(Fristensuche.Treffer::fehlversuche)
        .isEqualTo(1);

    Mandantenkontext.mit(
        MANDANT, () -> bearbeiten.zurueckstellen(frist, 5, Optional.empty(), jetzt));

    assertThat(trefferBei(jetzt.plus(Duration.ofDays(1)))).doesNotContain(frist);
    assertThat(status(frist)).isEqualTo("OFFEN");
  }

  private List<UUID> trefferBei(Instant zeitpunkt) {
    return suche.faellig(zeitpunkt, 1000).stream().map(Fristensuche.Treffer::frist).toList();
  }

  private int warteUndLaufe(CountDownLatch start) {
    try {
      start.await(10, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    return lauf.durchlaufen();
  }

  private UUID neuerVorgang() {
    return Mandantenkontext.mit(
        MANDANT, () -> anlegen.anlegen(anmeldung(neueMalo(), LocalDate.of(2026, 12, 1))));
  }

  private UUID versandfrist(UUID vorgang) {
    return jdbc.sql("select id from prozesse.frist where vorgang_id = :vorgang and art = 'VERSAND'")
        .param("vorgang", vorgang)
        .query(UUID.class)
        .single();
  }

  private String status(UUID frist) {
    return jdbc.sql("select status from prozesse.frist where id = :id")
        .param("id", frist)
        .query(String.class)
        .single();
  }
}
