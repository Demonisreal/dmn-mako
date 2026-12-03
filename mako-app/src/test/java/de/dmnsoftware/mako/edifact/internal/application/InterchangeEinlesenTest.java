package de.dmnsoftware.mako.edifact.internal.application;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.syntax.LeseGrenzen;
import de.dmnsoftware.edifact.testdaten.Eingangsnachrichten;
import de.dmnsoftware.edifact.testdaten.Rohnachricht;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.edifact.api.Abbruchgrund;
import de.dmnsoftware.mako.edifact.api.ContrlEmpfangen;
import de.dmnsoftware.mako.edifact.api.GelesenerGeschaeftsvorfall;
import de.dmnsoftware.mako.edifact.api.InterchangeAbgebrochen;
import de.dmnsoftware.mako.edifact.api.InterchangeGelesen;
import de.dmnsoftware.mako.edifact.api.InterchangeUnlesbar;
import de.dmnsoftware.mako.edifact.internal.domain.Interchangestatus;
import de.dmnsoftware.mako.edifact.internal.domain.Nachrichtenausschnitt;
import de.dmnsoftware.mako.transport.api.DateiEmpfangen;
import de.dmnsoftware.mako.transport.api.Eingangsdateien;
import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class InterchangeEinlesenTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:00Z");

  private final Testkennungen kennungen = new Testkennungen(23);
  private final MarktpartnerId netzbetreiber = kennungen.codenummer();
  private final MarktpartnerId lieferant = kennungen.codenummer();
  private final Eingangsnachrichten eingang = new Eingangsnachrichten(kennungen, JETZT);
  private final Testinterchange interchange = new Testinterchange(kennungen, JETZT);
  private final Map<UUID, byte[]> dateien = new ConcurrentHashMap<>();
  private final Speicher speicher = new Speicher();
  private final List<Object> ereignisse = new CopyOnWriteArrayList<>();

  @Test
  void gelesenesInterchangeWirdGespeichertUndGemeldet() {
    var datei =
        empfangen(
            interchange.bytes(
                netzbetreiber, lieferant, eingang.gueltig(55002, netzbetreiber, lieferant)));

    einlesen(Duration.ofSeconds(30)).einlesen(datei);

    assertThat(ereignisse).singleElement().isInstanceOf(InterchangeGelesen.class);
    var gelesen = (InterchangeGelesen) ereignisse.getFirst();
    assertThat(gelesen.dublette()).isFalse();
    assertThat(gelesen.eingang()).isEqualTo(datei.eingang());
    assertThat(gelesen.mandant()).isEqualTo("demo");
    assertThat(gelesen.empfangenUm()).isEqualTo(datei.empfangenUm());
    assertThat(gelesen.unb().kopf().empfaenger()).isEqualTo(lieferant);
    assertThat(gelesen.nachrichten())
        .singleElement()
        .satisfies(nachricht -> {
          assertThat(nachricht.position()).isEqualTo(1);
          assertThat(nachricht.geschaeftsvorfaelle())
              .singleElement()
              .isInstanceOfSatisfying(
                  GelesenerGeschaeftsvorfall.Vorgang.class,
                  vorgang -> assertThat(vorgang.pruefidentifikator()).contains("55002"));
          assertThat(speicher.nachrichten).containsKey(nachricht.nachricht());
        });
    assertThat(speicher.status).containsEntry(gelesen.interchange(), Interchangestatus.GELESEN);
  }

  @Test
  void contrlVomEmpfaengerUnsererDateiGehoertZuIhremAuftrag() {
    var auftrag = UUID.randomUUID();
    speicher.ausgaenge.put(lieferant.id() + "|" + netzbetreiber.id() + "|77", auftrag);
    var antwort = new Testnachrichten(JETZT).bestaetigung("77", lieferant, netzbetreiber);

    einlesen(Duration.ofSeconds(30))
        .einlesen(empfangen(interchange.bytes(netzbetreiber, lieferant, antwort)));

    assertThat(ereignisse)
        .filteredOn(ContrlEmpfangen.class::isInstance)
        .singleElement()
        .isInstanceOfSatisfying(
            ContrlEmpfangen.class,
            empfangen -> {
              assertThat(empfangen.auftrag()).isEqualTo(auftrag);
              assertThat(empfangen.datenaustauschreferenz()).isEqualTo("77");
            });
  }

  @Test
  void contrlEinesDrittenGehoertZuKeinemAuftrag() {
    var dritter = kennungen.codenummer();
    speicher.ausgaenge.put(lieferant.id() + "|" + netzbetreiber.id() + "|78", UUID.randomUUID());
    var antwort = new Testnachrichten(JETZT).bestaetigung("78", lieferant, dritter);

    einlesen(Duration.ofSeconds(30))
        .einlesen(empfangen(interchange.bytes(dritter, lieferant, antwort)));

    assertThat(ereignisse).noneMatch(ContrlEmpfangen.class::isInstance);
  }

  @Test
  void contrlAlsDubletteWirdKeinemAuftragNochmalZugeordnet() {
    speicher.ausgaenge.put(lieferant.id() + "|" + netzbetreiber.id() + "|79", UUID.randomUUID());
    speicher.dubletten = true;
    var antwort = new Testnachrichten(JETZT).bestaetigung("79", lieferant, netzbetreiber);

    einlesen(Duration.ofSeconds(30))
        .einlesen(empfangen(interchange.bytes(netzbetreiber, lieferant, antwort)));

    assertThat(ereignisse).noneMatch(ContrlEmpfangen.class::isInstance);
  }

  @Test
  void gleicheReferenzEinesAbsendersIstEineDublette() {
    var einlesen = einlesen(Duration.ofSeconds(30));
    speicher.dubletten = true;

    einlesen.einlesen(
        empfangen(
            interchange.bytes(
                netzbetreiber, lieferant, eingang.gueltig(55003, netzbetreiber, lieferant))));

    assertThat(ereignisse)
        .singleElement()
        .isInstanceOfSatisfying(InterchangeGelesen.class, e -> assertThat(e.dublette()).isTrue());
  }

  @Test
  void schonEingelesenErgibtKeinEreignis() {
    var datei =
        empfangen(
            interchange.bytes(
                netzbetreiber, lieferant, eingang.gueltig(55003, netzbetreiber, lieferant)));
    var einlesen = einlesen(Duration.ofSeconds(30));

    einlesen.einlesen(datei);
    einlesen.einlesen(datei);
    einlesen.einlesen(empfangen("UNA:+.? 'UNB+UNOC:2'".getBytes(ISO_8859_1), datei.eingang()));

    assertThat(ereignisse).hasSize(1);
    assertThat(speicher.nachrichten).hasSize(1);
  }

  @Test
  void unlesbaresInterchangeWirdGemeldet() {
    var datei = empfangen("UNB+UNOC:3+9900000000001:500'".getBytes(ISO_8859_1));

    einlesen(Duration.ofSeconds(30)).einlesen(datei);

    assertThat(ereignisse)
        .singleElement()
        .isInstanceOfSatisfying(
            InterchangeUnlesbar.class,
            unlesbar -> {
              assertThat(unlesbar.eingang()).isEqualTo(datei.eingang());
              assertThat(unlesbar.befunde()).hasSize(1);
            });
    assertThat(speicher.status).containsValue(Interchangestatus.UNLESBAR);
  }

  @Test
  void zuLangesLesenWirdAbgebrochen() {
    var nachrichten =
        IntStream.range(0, 200)
            .mapToObj(i -> eingang.gueltig(13025, netzbetreiber, lieferant))
            .toArray(Rohnachricht[]::new);
    var datei = empfangen(interchange.bytes(netzbetreiber, lieferant, nachrichten));

    einlesen(Duration.ZERO).einlesen(datei);

    assertThat(ereignisse)
        .singleElement()
        .isInstanceOfSatisfying(
            InterchangeAbgebrochen.class,
            abgebrochen -> {
              assertThat(abgebrochen.eingang()).isEqualTo(datei.eingang());
              assertThat(abgebrochen.grund()).isEqualTo(Abbruchgrund.LESEZEIT_UEBERSCHRITTEN);
              assertThat(abgebrochen.empfangenUm()).isEqualTo(datei.empfangenUm());
            });
    assertThat(speicher.status).containsValue(Interchangestatus.ABGEBROCHEN);
  }

  @Test
  void nieMehrLesungenGleichzeitigAlsPlaetze() throws InterruptedException {
    var offen = new AtomicInteger();
    var hoechstens = new AtomicInteger();
    var freigabe = new CountDownLatch(1);
    Eingangsdateien gebremst =
        (mandant, id) -> {
          hoechstens.accumulateAndGet(offen.incrementAndGet(), Math::max);
          try {
            freigabe.await();
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
          offen.decrementAndGet();
          return new ByteArrayInputStream(dateien.get(id));
        };
    var einlesen = einlesen(Duration.ofSeconds(30), 4, gebremst);
    var eingaenge =
        IntStream.range(0, 12)
            .mapToObj(i ->
                empfangen(
                    interchange.bytes(
                        netzbetreiber,
                        lieferant,
                        eingang.gueltig(55003, netzbetreiber, lieferant))))
            .toList();

    try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
      eingaenge.forEach(datei -> threads.execute(() -> einlesen.einlesen(datei)));
      await().atMost(Duration.ofSeconds(10)).until(() -> offen.get() == 4);
      await()
          .during(Duration.ofMillis(300))
          .atMost(Duration.ofSeconds(2))
          .until(() -> offen.get() == 4);
      freigabe.countDown();
      threads.shutdown();
      assertThat(threads.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
    }

    assertThat(hoechstens).hasValue(4);
    assertThat(ereignisse).hasSize(12).allMatch(InterchangeGelesen.class::isInstance);
  }

  @Test
  @Timeout(30)
  void abgebrochenesLesenGibtSeinenPlatzFrei() {
    var nachrichten =
        IntStream.range(0, 200)
            .mapToObj(i -> eingang.gueltig(13025, netzbetreiber, lieferant))
            .toArray(Rohnachricht[]::new);
    var einlesen = einlesen(Duration.ZERO, 1, this::oeffnen);

    for (int i = 0; i < 3; i++) {
      einlesen.einlesen(empfangen(interchange.bytes(netzbetreiber, lieferant, nachrichten)));
    }

    assertThat(ereignisse).hasSize(3).allMatch(InterchangeAbgebrochen.class::isInstance);
  }

  private InterchangeEinlesen einlesen(Duration lesezeit) {
    return einlesen(lesezeit, 4, this::oeffnen);
  }

  private ByteArrayInputStream oeffnen(String mandant, UUID eingang) {
    return new ByteArrayInputStream(dateien.get(eingang));
  }

  private InterchangeEinlesen einlesen(
      Duration lesezeit, int paralleleLesungen, Eingangsdateien quelle) {
    var regeln =
        new Mandantenregeln() {
          @Override
          public Duration lesezeit() {
            return lesezeit;
          }

          @Override
          public int paralleleLesungen() {
            return paralleleLesungen;
          }

          @Override
          public LeseGrenzen lesegrenzen() {
            return LeseGrenzen.STANDARD;
          }

          @Override
          public List<MarktpartnerId> marktpartner(String mandant) {
            return List.of(lieferant);
          }
        };
    return new InterchangeEinlesen(
        quelle,
        regeln,
        new InterchangeSpeichern(speicher, ereignisse::add, Clock.fixed(JETZT, ZoneOffset.UTC)));
  }

  private DateiEmpfangen empfangen(byte[] inhalt) {
    return empfangen(inhalt, UUID.randomUUID());
  }

  private DateiEmpfangen empfangen(byte[] inhalt, UUID eingang) {
    dateien.put(eingang, inhalt);
    return new DateiEmpfangen(eingang, "demo", JETZT, inhalt.length, "0".repeat(64));
  }

  private static final class Speicher implements Interchanges {

    private final Map<UUID, UUID> eingaenge = new ConcurrentHashMap<>();
    private final Map<UUID, Interchangestatus> status = new ConcurrentHashMap<>();
    private final Map<UUID, Nachrichtenausschnitt> nachrichten = new ConcurrentHashMap<>();
    private final Map<String, UUID> ausgaenge = new ConcurrentHashMap<>();
    private boolean dubletten;

    @Override
    public Anlage gelesenAnlegen(
        UUID id,
        String mandant,
        UUID eingang,
        Interchangekopf kopf,
        byte[] kopfdaten,
        Instant erfasstUm) {
      if (eingaenge.containsKey(eingang)) {
        return Anlage.VORHANDEN;
      }
      eingaenge.put(eingang, id);
      status.put(id, dubletten ? Interchangestatus.DUBLETTE : Interchangestatus.GELESEN);
      return dubletten ? Anlage.DUBLETTE : Anlage.NEU;
    }

    @Override
    public boolean ohneKopfAnlegen(
        UUID id, String mandant, UUID eingang, Interchangestatus neuerStatus, Instant erfasstUm) {
      if (eingaenge.putIfAbsent(eingang, id) != null) {
        return false;
      }
      status.put(id, neuerStatus);
      return true;
    }

    @Override
    public void nachrichtAnlegen(
        UUID id, String mandant, UUID interchange, Nachrichtenausschnitt ausschnitt) {
      nachrichten.put(id, ausschnitt);
    }

    @Override
    public String naechsteDatenaustauschreferenz() {
      return "1";
    }

    @Override
    public boolean ausgangAnlegen(
        UUID id,
        String mandant,
        UUID auftrag,
        String absender,
        String empfaenger,
        String referenz,
        Instant erfasstUm) {
      return true;
    }

    @Override
    public Optional<Ausgehend> alsVersendet(String mandant, UUID auftrag, Instant versendetUm) {
      return Optional.empty();
    }

    @Override
    public Optional<UUID> auftragZu(
        String mandant, String absender, String empfaenger, String referenz) {
      return Optional.ofNullable(ausgaenge.get(absender + "|" + empfaenger + "|" + referenz));
    }
  }
}
