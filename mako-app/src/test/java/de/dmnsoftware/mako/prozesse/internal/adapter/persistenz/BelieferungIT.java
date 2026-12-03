package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import static de.dmnsoftware.mako.prozesse.Prozessumgebung.MANDANT;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.neueMalo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.Prozessattrappen;
import de.dmnsoftware.mako.prozesse.internal.application.Belieferungen;
import de.dmnsoftware.mako.prozesse.internal.application.Marktlokationen;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.support.TransactionTemplate;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@Import(Prozessattrappen.class)
class BelieferungIT {

  private static final LocalDate ERSTER = LocalDate.of(2026, 1, 1);

  private final Belieferungen belieferungen;
  private final Marktlokationen marktlokationen;
  private final JdbcClient jdbc;
  private final TransactionTemplate transaktion;

  @Autowired
  BelieferungIT(
      Belieferungen belieferungen,
      Marktlokationen marktlokationen,
      JdbcClient jdbc,
      TransactionTemplate transaktion) {
    this.belieferungen = belieferungen;
    this.marktlokationen = marktlokationen;
    this.jdbc = jdbc;
    this.transaktion = transaktion;
  }

  @Test
  void belieferungBeginntUndEndet() {
    var marktlokation =
        imMandanten(() -> marktlokationen.anlegen(neueMalo().id(), "9900000000029"));
    imMandanten(() -> {
      belieferungen.anlegen(
          marktlokation.id(), "K1", ERSTER, Optional.of(LocalDate.of(2026, 6, 30)));
      return null;
    });

    assertThat(imMandanten(() -> belieferungen.am(marktlokation.id(), ERSTER)))
        .hasValueSatisfying(belieferung -> {
          assertThat(belieferung.kundennummer()).isEqualTo("K1");
          assertThat(belieferung.vertragsbindungBis()).contains(LocalDate.of(2026, 6, 30));
        });
    assertThat(imMandanten(() -> belieferungen.am(marktlokation.id(), ERSTER.minusDays(1))))
        .isEmpty();
    assertThat(
            imMandanten(
                () -> belieferungen.ueberschneidet(marktlokation.id(), ERSTER.plusYears(1))))
        .isTrue();

    var ende = LocalDate.of(2026, 12, 1);
    imMandanten(() -> {
      belieferungen.beenden(marktlokation.id(), ende);
      return null;
    });

    assertThat(imMandanten(() -> belieferungen.am(marktlokation.id(), ende.minusDays(1))))
        .isPresent();
    assertThat(imMandanten(() -> belieferungen.am(marktlokation.id(), ende))).isEmpty();
    assertThat(imMandanten(() -> belieferungen.ueberschneidet(marktlokation.id(), ende))).isFalse();
  }

  @Test
  void ueberlappendeBelieferungenLehntDieDatenbankAb() {
    var marktlokation =
        imMandanten(() -> marktlokationen.anlegen(neueMalo().id(), "9900000000029"));
    einfuegen(marktlokation.id(), ERSTER, null, "GEPLANT");

    assertThatThrownBy(() -> einfuegen(marktlokation.id(), ERSTER.plusMonths(3), null, "GEPLANT"))
        .isInstanceOf(DataIntegrityViolationException.class);
    einfuegen(marktlokation.id(), ERSTER.plusMonths(3), null, "STORNIERT");
  }

  @Test
  void anschliessendeBelieferungUeberlapptNicht() {
    var marktlokation =
        imMandanten(() -> marktlokationen.anlegen(neueMalo().id(), "9900000000029"));
    einfuegen(marktlokation.id(), ERSTER, LocalDate.of(2026, 3, 1), "BEENDET");

    einfuegen(marktlokation.id(), LocalDate.of(2026, 3, 1), null, "GEPLANT");
  }

  @Test
  void pruefzifferDerDatenbankGleichtDerDomain() {
    var zufall = new Random(20261123L);
    List<String> kennungen = new ArrayList<>();
    for (int i = 0; i < 1_000; i++) {
      var gueltig =
          MaloId.mitPruefziffer(
              String.valueOf(1_000_000_000L + Math.floorMod(zufall.nextLong(), 9_000_000_000L)));
      kennungen.add(gueltig.id());
      kennungen.add(
          gueltig.id().substring(0, 10)
              + (gueltig.id().charAt(10) - '0' + 1 + zufall.nextInt(9)) % 10);
    }
    kennungen.addAll(List.of("0123456789", "01234567890", "1234567890A", "123456789012", ""));

    for (var kennung : kennungen) {
      var datenbank =
          jdbc.sql("select prozesse.malo_id_gueltig(:id)")
              .param("id", kennung)
              .query(Boolean.class)
              .single();
      assertThat(datenbank).as(kennung).isEqualTo(gueltig(kennung));
    }
  }

  private static boolean gueltig(String kennung) {
    try {
      new MaloId(kennung);
      return true;
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  private void einfuegen(UUID marktlokation, LocalDate beginn, LocalDate ende, String status) {
    jdbc.sql(
            """
            insert into prozesse.belieferung
              (id, mandant_id, marktlokation_id, kundennummer, beginn, ende, status, version)
            values (:id, :mandant, :marktlokation, 'K', :beginn, :ende, :status, 0)
            """)
        .param("id", UUID.randomUUID())
        .param("mandant", MANDANT)
        .param("marktlokation", marktlokation)
        .param("beginn", beginn)
        .param("ende", ende)
        .param("status", status)
        .update();
  }

  private <T> T imMandanten(Supplier<T> arbeit) {
    return Mandantenkontext.mit(MANDANT, () -> transaktion.execute(_ -> arbeit.get()));
  }
}
