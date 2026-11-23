package de.dmnsoftware.mako.prozesse.internal.adapter.ereignisse;

import static de.dmnsoftware.mako.prozesse.Prozessumgebung.MANDANT;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.NETZ;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.WIR;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.anmeldung;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.geprueft;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.mitternacht;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.neueMalo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import de.dmnsoftware.edifact.testdaten.Partnernachrichten;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.Prozessattrappen;
import de.dmnsoftware.mako.prozesse.internal.application.Belieferung;
import de.dmnsoftware.mako.prozesse.internal.application.Belieferungen;
import de.dmnsoftware.mako.prozesse.internal.application.LieferbeginnAnlegen;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@Import({Prozessattrappen.class, VorgangNebenlaeufigIT.Halt.class})
class VorgangNebenlaeufigIT {

  private static final LocalDate BEGINN = LocalDate.of(2026, 12, 1);
  private static final AtomicBoolean ANHALTEN = new AtomicBoolean();
  private static final CountDownLatch ANGEHALTEN = new CountDownLatch(1);
  private static final CountDownLatch WEITER = new CountDownLatch(1);
  private static final AtomicInteger PRUEFUNGEN = new AtomicInteger();

  @TestConfiguration(proxyBeanMethods = false)
  static class Halt {

    @Bean
    @Primary
    Belieferungen anhaltendeBelieferungen(@Qualifier("jpaBelieferungen") Belieferungen echte) {
      return new Belieferungen() {
        @Override
        public Optional<Belieferung> am(UUID marktlokation, LocalDate tag) {
          return echte.am(marktlokation, tag);
        }

        @Override
        public boolean ueberschneidet(UUID marktlokation, LocalDate beginn) {
          PRUEFUNGEN.incrementAndGet();
          if (ANHALTEN.compareAndSet(true, false)) {
            ANGEHALTEN.countDown();
            try {
              WEITER.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            }
          }
          return echte.ueberschneidet(marktlokation, beginn);
        }

        @Override
        public void anlegen(
            UUID marktlokation,
            String kundennummer,
            LocalDate beginn,
            Optional<LocalDate> vertragsbindungBis) {
          echte.anlegen(marktlokation, kundennummer, beginn, vertragsbindungBis);
        }

        @Override
        public void beenden(UUID marktlokation, LocalDate ende) {
          echte.beenden(marktlokation, ende);
        }
      };
    }
  }

  private final LieferbeginnAnlegen anlegen;
  private final Eingangsereignisse eingang;
  private final JdbcClient jdbc;

  @Autowired
  VorgangNebenlaeufigIT(LieferbeginnAnlegen anlegen, Eingangsereignisse eingang, JdbcClient jdbc) {
    this.anlegen = anlegen;
    this.eingang = eingang;
    this.jdbc = jdbc;
  }

  @Test
  void konkurrierendeAenderungWirdWiederholtStattVerloren() throws Exception {
    var malo = neueMalo();
    var vorgang = Mandantenkontext.mit(MANDANT, () -> anlegen.anlegen(anmeldung(malo, BEGINN)));
    var nummer =
        jdbc.sql("select vorgangsnummer from prozesse.vorgang where id = :id")
            .param("id", vorgang)
            .query(String.class)
            .single();
    ANHALTEN.set(true);

    eingang.geprueft(
        geprueft(
            MANDANT,
            new Partnernachrichten(Instant.now())
                .anmeldebestaetigung(
                    new Partnernachrichten.Vorgangskopf(NETZ, WIR, "NB-N1"),
                    nummer,
                    malo,
                    mitternacht(BEGINN),
                    Partnernachrichten.Anlass.WECHSEL),
            NETZ,
            "NB-N1",
            "55002",
            Instant.now()));
    assertThat(ANGEHALTEN.await(10, TimeUnit.SECONDS)).isTrue();
    jdbc.sql("update prozesse.vorgang set version = version + 1 where id = :id")
        .param("id", vorgang)
        .update();
    WEITER.countDown();

    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(status(vorgang)).isEqualTo("ZUGEORDNET"));
    assertThat(schritte(vorgang)).containsExactly("BESTAETIGT");
    assertThat(PRUEFUNGEN).hasValue(2);
    assertThat(
            jdbc.sql(
                    "select count(*) from prozesse.belieferung b join prozesse.marktlokation m"
                        + " on m.id = b.marktlokation_id where m.malo_id = :malo")
                .param("malo", malo.id())
                .query(Long.class)
                .single())
        .isEqualTo(1);
  }

  private String status(UUID vorgang) {
    return jdbc.sql("select status from prozesse.vorgang where id = :id")
        .param("id", vorgang)
        .query(String.class)
        .single();
  }

  private List<String> schritte(UUID vorgang) {
    return jdbc.sql(
            "select ereignis from prozesse.vorgang_schritt where vorgang_id = :id order by nummer")
        .param("id", vorgang)
        .query(String.class)
        .list();
  }
}
