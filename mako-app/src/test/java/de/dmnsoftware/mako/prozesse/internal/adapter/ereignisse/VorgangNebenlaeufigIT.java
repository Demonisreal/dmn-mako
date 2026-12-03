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

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.testdaten.Partnernachrichten;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.edifact.api.NachrichtVersendet;
import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.Prozessattrappen;
import de.dmnsoftware.mako.prozesse.internal.application.Fristenlauf;
import de.dmnsoftware.mako.prozesse.internal.application.LieferbeginnAnlegen;
import de.dmnsoftware.mako.prozesse.internal.application.Prozess;
import de.dmnsoftware.mako.prozesse.internal.application.Referenzart;
import de.dmnsoftware.mako.prozesse.internal.application.Vorgaenge;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Vorgangsschritt;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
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

  private static final Instant JETZT = Instant.parse("2026-11-23T09:00:00Z");
  private static final LocalDate BEGINN = LocalDate.of(2026, 12, 1);
  private static final AtomicReference<UUID> ANHALTEN = new AtomicReference<>();
  private static final AtomicInteger FORTSCHREIBUNGEN = new AtomicInteger();
  private static volatile UUID beobachtet;
  private static volatile CountDownLatch angehalten;
  private static volatile CountDownLatch weiter;

  @TestConfiguration(proxyBeanMethods = false)
  static class Halt {

    @Bean
    @Primary
    Clock feste() {
      return Clock.fixed(JETZT, ZoneOffset.UTC);
    }

    @Bean
    @Primary
    Vorgaenge anhaltendeVorgaenge(@Qualifier("jpaVorgaenge") Vorgaenge echte) {
      return new Vorgaenge() {
        @Override
        public void anlegen(Prozess prozess, List<Aktion> aktionen, Instant jetzt) {
          echte.anlegen(prozess, aktionen, jetzt);
        }

        @Override
        public void fortschreiben(
            Prozess prozess,
            Vorgangsschritt<?, ?> schritt,
            Optional<UUID> nachricht,
            Map<String, String> details,
            Instant jetzt) {
          var vorgang = prozess.kopf().id();
          if (vorgang.equals(beobachtet)) {
            FORTSCHREIBUNGEN.incrementAndGet();
          }
          var halt = ANHALTEN.get();
          if (vorgang.equals(halt) && ANHALTEN.compareAndSet(halt, null)) {
            angehalten.countDown();
            try {
              weiter.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            }
          }
          echte.fortschreiben(prozess, schritt, nachricht, details, jetzt);
        }

        @Override
        public Optional<Prozess> laden(UUID vorgang) {
          return echte.laden(vorgang);
        }

        @Override
        public Optional<UUID> zurReferenz(Referenzart art, String partner, String wert) {
          return echte.zurReferenz(art, partner, wert);
        }

        @Override
        public void verweisen(UUID vorgang, Referenzart art, String partner, String wert) {
          echte.verweisen(vorgang, art, partner, wert);
        }

        @Override
        public Optional<UUID> offenerLieferbeginn(UUID marktlokation, LocalDate zuordnungsbeginn) {
          return echte.offenerLieferbeginn(marktlokation, zuordnungsbeginn);
        }
      };
    }
  }

  private final LieferbeginnAnlegen anlegen;
  private final Eingangsereignisse eingang;
  private final Versandereignisse versand;
  private final Fristenlauf fristenlauf;
  private final JdbcClient jdbc;

  @Autowired
  VorgangNebenlaeufigIT(
      LieferbeginnAnlegen anlegen,
      Eingangsereignisse eingang,
      Versandereignisse versand,
      Fristenlauf fristenlauf,
      JdbcClient jdbc) {
    this.anlegen = anlegen;
    this.eingang = eingang;
    this.versand = versand;
    this.fristenlauf = fristenlauf;
    this.jdbc = jdbc;
  }

  @Test
  void konkurrierendeAenderungWirdWiederholtStattVerloren() throws Exception {
    var malo = neueMalo();
    var vorgang = Mandantenkontext.mit(MANDANT, () -> anlegen.anlegen(anmeldung(malo, BEGINN)));
    anhaltenBei(vorgang);

    eingang.geprueft(bestaetigung(malo, vorgang, "NB-N1"));
    assertThat(angehalten.await(10, TimeUnit.SECONDS)).isTrue();
    gleichzeitigVersendet(vorgang);
    weiter.countDown();

    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(status(vorgang)).isEqualTo("ZUGEORDNET"));
    assertThat(schritte(vorgang)).containsExactly("VERSENDET", "BESTAETIGT");
    assertThat(FORTSCHREIBUNGEN).hasValue(2);
    assertThat(
            jdbc.sql(
                    "select count(*) from prozesse.belieferung b join prozesse.marktlokation m"
                        + " on m.id = b.marktlokation_id where m.malo_id = :malo")
                .param("malo", malo.id())
                .query(Long.class)
                .single())
        .isEqualTo(1);
  }

  @Test
  void fristablaufWaehrendDerBestaetigungGehtNichtVerloren() throws Exception {
    var malo = neueMalo();
    var vorgang = Mandantenkontext.mit(MANDANT, () -> anlegen.anlegen(anmeldung(malo, BEGINN)));
    versand.versendet(
        new NachrichtVersendet(
            auftrag(vorgang), MANDANT, UUID.randomUUID(), "MK1", "UTILMD_1.txt", JETZT));
    await().atMost(Duration.ofSeconds(10)).until(() -> status(vorgang).equals("GESENDET"));
    jdbc.sql(
            """
            update prozesse.frist set faellig_um = :faellig, erinnern_um = null
            where vorgang_id = :id and art = 'ANTWORT_NB'
            """)
        .param("faellig", Timestamp.from(JETZT.minusSeconds(60)))
        .param("id", vorgang)
        .update();
    anhaltenBei(vorgang);

    var lauf = CompletableFuture.supplyAsync(fristenlauf::durchlaufen, Thread::startVirtualThread);
    assertThat(angehalten.await(10, TimeUnit.SECONDS)).isTrue();
    eingang.geprueft(bestaetigung(malo, vorgang, "NB-N2"));
    await().atMost(Duration.ofSeconds(10)).until(() -> wartetAufDieFrist() > 0);
    weiter.countDown();
    lauf.get(20, TimeUnit.SECONDS);

    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(status(vorgang)).isEqualTo("ZUGEORDNET"));
    assertThat(schritte(vorgang)).containsExactly("VERSENDET", "FRIST_ANTWORT_NB", "BESTAETIGT");
  }

  private void anhaltenBei(UUID vorgang) {
    FORTSCHREIBUNGEN.set(0);
    beobachtet = vorgang;
    angehalten = new CountDownLatch(1);
    weiter = new CountDownLatch(1);
    ANHALTEN.set(vorgang);
  }

  private NachrichtGeprueft bestaetigung(MaloId malo, UUID vorgang, String partnernummer) {
    var nummer =
        jdbc.sql("select vorgangsnummer from prozesse.vorgang where id = :id")
            .param("id", vorgang)
            .query(String.class)
            .single();
    return geprueft(
        MANDANT,
        new Partnernachrichten(JETZT)
            .anmeldebestaetigung(
                new Partnernachrichten.Vorgangskopf(NETZ, WIR, partnernummer),
                nummer,
                malo,
                mitternacht(BEGINN),
                Partnernachrichten.Anlass.WECHSEL),
        NETZ,
        partnernummer,
        "55002",
        JETZT);
  }

  private UUID auftrag(UUID vorgang) {
    return UUID.fromString(
        jdbc.sql(
                "select wert from prozesse.vorgang_referenz where vorgang_id = :vorgang"
                    + " and art = 'VERSANDAUFTRAG'")
            .param("vorgang", vorgang)
            .query(String.class)
            .single());
  }

  private long wartetAufDieFrist() {
    return jdbc.sql(
            """
            select count(*) from pg_stat_activity
            where wait_event_type = 'Lock' and query like 'update prozesse.frist%'
            """)
        .query(Long.class)
        .single();
  }

  private void gleichzeitigVersendet(UUID vorgang) {
    jdbc.sql(
            """
            update prozesse.vorgang
            set version = version + 1, schrittnummer = schrittnummer + 1, status = 'GESENDET'
            where id = :id
            """)
        .param("id", vorgang)
        .update();
    jdbc.sql(
            """
            insert into prozesse.vorgang_schritt
              (id, mandant_id, vorgang_id, nummer, ereignis, von_status, nach_status, ergebnis,
               details, zeitpunkt)
            select gen_random_uuid(), mandant_id, id, schrittnummer, 'VERSENDET', 'ANGELEGT',
                   'GESENDET', 'WEITER', '{}', now()
            from prozesse.vorgang where id = :id
            """)
        .param("id", vorgang)
        .update();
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
