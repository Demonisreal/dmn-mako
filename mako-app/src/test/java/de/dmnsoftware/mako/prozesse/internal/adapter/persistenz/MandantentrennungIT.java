package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import static de.dmnsoftware.mako.prozesse.Prozessumgebung.ANDERER_MANDANT;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.MANDANT;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.NETZ;
import static de.dmnsoftware.mako.prozesse.Prozessumgebung.neueMalo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.Pruefidentifikator;
import de.dmnsoftware.mako.TestUmgebung;
import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.Prozessattrappen;
import de.dmnsoftware.mako.prozesse.internal.application.Lieferendesuche;
import de.dmnsoftware.mako.pruefung.api.Zuordnungsauskunft;
import de.dmnsoftware.mako.pruefung.api.Zuordnungsbefund;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.data.repository.Repository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.ClassUtils;

@ApplicationModuleTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestUmgebung.class)
@Import(Prozessattrappen.class)
class MandantentrennungIT {

  private record Bestand(
      MaloId malo,
      UUID marktlokation,
      UUID belieferung,
      UUID vorgang,
      String vorgangsnummer,
      UUID frist,
      UUID nachricht) {}

  private final ApplicationContext kontext;
  private final JdbcClient jdbc;
  private final TransactionTemplate transaktion;
  private final MarktlokationRepository marktlokationen;
  private final BelieferungRepository belieferungen;
  private final VorgangRepository vorgaenge;
  private final VorgangsschrittRepository schritte;
  private final FristRepository fristen;
  private final VorgangsreferenzRepository referenzen;
  private final EingangVerarbeitetRepository eingaenge;
  private final ApiAnfrageRepository anfragen;
  private final Zuordnungsauskunft auskunft;
  private final Lieferendesuche lieferenden;
  private Bestand fremd;

  @Autowired
  MandantentrennungIT(
      ApplicationContext kontext,
      JdbcClient jdbc,
      TransactionTemplate transaktion,
      MarktlokationRepository marktlokationen,
      BelieferungRepository belieferungen,
      VorgangRepository vorgaenge,
      VorgangsschrittRepository schritte,
      FristRepository fristen,
      VorgangsreferenzRepository referenzen,
      EingangVerarbeitetRepository eingaenge,
      ApiAnfrageRepository anfragen,
      Zuordnungsauskunft auskunft,
      Lieferendesuche lieferenden) {
    this.kontext = kontext;
    this.jdbc = jdbc;
    this.transaktion = transaktion;
    this.marktlokationen = marktlokationen;
    this.belieferungen = belieferungen;
    this.vorgaenge = vorgaenge;
    this.schritte = schritte;
    this.fristen = fristen;
    this.referenzen = referenzen;
    this.eingaenge = eingaenge;
    this.anfragen = anfragen;
    this.auskunft = auskunft;
    this.lieferenden = lieferenden;
  }

  private Map<String, Consumer<Bestand>> repositorymethoden() {
    return geordnet(
        Map.entry(
            "MarktlokationRepository#findById",
            daten -> assertThat(marktlokationen.findById(daten.marktlokation())).isEmpty()),
        Map.entry(
            "MarktlokationRepository#findByMalo",
            daten -> assertThat(marktlokationen.findByMalo(daten.malo().id())).isEmpty()),
        Map.entry(
            "MarktlokationRepository#save",
            daten ->
                schreibenAendertNichts(
                    () ->
                        marktlokationen.save(
                            new MarktlokationEntity(
                                daten.marktlokation(), daten.malo().id(), "9900000000045", "IMS")),
                    "marktlokation",
                    daten.marktlokation())),
        Map.entry(
            "BelieferungRepository#findByMarktlokationAndStatusNot",
            daten ->
                assertThat(
                        belieferungen.findByMarktlokationAndStatusNot(
                            daten.marktlokation(), "STORNIERT"))
                    .isEmpty()),
        Map.entry(
            "BelieferungRepository#save",
            daten ->
                schreibenAendertNichts(
                    () ->
                        belieferungen.save(
                            new BelieferungEntity(
                                daten.belieferung(),
                                daten.marktlokation(),
                                "X",
                                LocalDate.of(2020, 1, 1),
                                null)),
                    "belieferung",
                    daten.belieferung())),
        Map.entry(
            "VorgangRepository#findById",
            daten -> assertThat(vorgaenge.findById(daten.vorgang())).isEmpty()),
        Map.entry(
            "VorgangRepository#findByArtAndMarktlokationAndZuordnungsbeginnAndAbgeschlossenFalse",
            daten ->
                assertThat(
                        vorgaenge.findByArtAndMarktlokationAndZuordnungsbeginnAndAbgeschlossenFalse(
                            "LIEFERBEGINN", daten.marktlokation(), LocalDate.of(2026, 12, 1)))
                    .isEmpty()),
        Map.entry(
            "VorgangRepository#save",
            daten ->
                schreibenAendertNichts(
                    () ->
                        vorgaenge.save(
                            new VorgangEntity(
                                daten.vorgang(),
                                "LIEFERBEGINN",
                                daten.marktlokation(),
                                "9900000000045",
                                LocalDate.of(2026, 12, 1),
                                "VX",
                                "K",
                                null,
                                Instant.now())),
                    "vorgang",
                    daten.vorgang())),
        Map.entry(
            "VorgangRepository#saveAndFlush",
            daten ->
                schreibenAendertNichts(
                    () ->
                        vorgaenge.saveAndFlush(
                            new VorgangEntity(
                                daten.vorgang(),
                                "LIEFERBEGINN",
                                daten.marktlokation(),
                                "9900000000045",
                                LocalDate.of(2026, 12, 1),
                                "VX",
                                "K",
                                null,
                                Instant.now())),
                    "vorgang",
                    daten.vorgang())),
        Map.entry(
            "VorgangsschrittRepository#findByVorgangOrderByNummer",
            daten -> assertThat(schritte.findByVorgangOrderByNummer(daten.vorgang())).isEmpty()),
        Map.entry(
            "VorgangsschrittRepository#save",
            daten -> {
              schritte.save(
                  new VorgangsschrittEntity(
                      UUID.randomUUID(),
                      daten.vorgang(),
                      99,
                      "ANERKANNT",
                      "ANGELEGT",
                      "ANERKANNT",
                      "WEITER",
                      null,
                      Map.of(),
                      Instant.now()));
              assertThat(schritteVon(daten.vorgang(), MANDANT)).isEqualTo(1);
            }),
        Map.entry(
            "FristRepository#findByVorgang",
            daten -> assertThat(fristen.findByVorgang(daten.vorgang())).isEmpty()),
        Map.entry(
            "FristRepository#sperren",
            daten -> {
              Optional<FristEntity> gesperrt =
                  transaktion.execute(_ -> fristen.sperren(daten.frist()));
              assertThat(gesperrt).isEmpty();
            }),
        Map.entry(
            "FristRepository#save",
            daten ->
                schreibenAendertNichts(
                    () -> {
                      var frist = new FristEntity(daten.frist(), daten.vorgang(), "APERAK");
                      frist.termin(1, Instant.now(), null);
                      fristen.save(frist);
                    },
                    "frist",
                    daten.frist())),
        Map.entry(
            "VorgangsreferenzRepository#findById",
            daten ->
                assertThat(
                        referenzen.findById(
                            new VorgangsreferenzEntity.Schluessel(
                                "VORGANGSNUMMER_EIGEN", "", daten.vorgangsnummer())))
                    .isEmpty()),
        Map.entry(
            "VorgangsreferenzRepository#save",
            daten -> {
              referenzen.save(
                  new VorgangsreferenzEntity(
                      new VorgangsreferenzEntity.Schluessel(
                          "VORGANGSNUMMER_EIGEN", "", daten.vorgangsnummer()),
                      daten.vorgang()));
              assertThat(referenzVon(daten.vorgangsnummer(), MANDANT)).isEqualTo(1);
            }),
        Map.entry(
            "EingangVerarbeitetRepository#existsById",
            daten ->
                assertThat(
                        eingaenge.existsById(
                            new EingangVerarbeitetEntity.Schluessel(daten.nachricht(), "NB-1")))
                    .isFalse()),
        Map.entry(
            "EingangVerarbeitetRepository#save",
            daten -> {
              eingaenge.save(
                  new EingangVerarbeitetEntity(
                      new EingangVerarbeitetEntity.Schluessel(daten.nachricht(), "NB-1"),
                      Instant.now()));
              assertThat(
                      jdbc.sql(
                              "select count(*) from prozesse.eingang_verarbeitet"
                                  + " where nachricht_id = :id and mandant_id = :mandant")
                          .param("id", daten.nachricht())
                          .param("mandant", MANDANT)
                          .query(Long.class)
                          .single())
                  .isEqualTo(1);
            }),
        Map.entry(
            "ApiAnfrageRepository#findById",
            daten -> assertThat(anfragen.findById(daten.nachricht().toString())).isEmpty()),
        Map.entry(
            "ApiAnfrageRepository#save",
            daten -> {
              transaktion.executeWithoutResult(_ ->
                  anfragen.save(
                      new ApiAnfrageEntity(
                          daten.nachricht().toString(), "anders", daten.vorgang(), Instant.now())));
              assertThat(fingerabdruck(daten.nachricht().toString(), MANDANT)).isEqualTo("fremd");
            }),
        Map.entry(
            "ApiAnfrageRepository#aufraeumen",
            daten -> {
              transaktion.executeWithoutResult(
                  _ -> anfragen.aufraeumen(Instant.now().minus(Duration.ofHours(1))));
              assertThat(fingerabdruck(daten.nachricht().toString(), MANDANT)).isEqualTo("fremd");
            }));
  }

  @SafeVarargs
  private static Map<String, Consumer<Bestand>> geordnet(
      Map.Entry<String, Consumer<Bestand>>... eintraege) {
    Map<String, Consumer<Bestand>> tabelle = new LinkedHashMap<>();
    for (var eintrag : eintraege) {
      tabelle.put(eintrag.getKey(), eintrag.getValue());
    }
    return tabelle;
  }

  private Map<String, Consumer<Bestand>> jdbcZugriffe() {
    return Map.of(
        "JdbcZuordnungsauskunft#pruefe",
        daten -> {
          for (var pid : List.of("55002", "55010", "55037")) {
            assertThat(
                    auskunft.pruefe(
                        ANDERER_MANDANT,
                        Pruefidentifikator.aus(pid),
                        NETZ,
                        Optional.of(daten.vorgangsnummer()),
                        Optional.of(daten.malo()),
                        LocalDate.of(2026, 6, 1)))
                .as(pid)
                .isInstanceOf(Zuordnungsbefund.NichtZugeordnet.class);
          }
        },
        "JdbcZuordnungsauskunft#zuordenbar",
        daten ->
            assertThat(
                    lieferenden.zuordenbar(
                        ANDERER_MANDANT, daten.malo().id(), NETZ.id(), LocalDate.of(2026, 12, 1)))
                .isEmpty(),
        "JdbcFristensuche#faellig",
        _ -> {},
        "JdbcFristensuche#zuErinnern",
        _ -> {});
  }

  @BeforeEach
  void fremdenBestandAnlegen() {
    var malo = neueMalo();
    var marktlokation = UUID.randomUUID();
    var belieferung = UUID.randomUUID();
    var vorgang = UUID.randomUUID();
    var frist = UUID.randomUUID();
    var nachricht = UUID.randomUUID();
    var nummer = "V" + vorgang.toString().substring(0, 8).toUpperCase(Locale.ROOT);
    jdbc.sql(
            """
            insert into prozesse.marktlokation (id, mandant_id, malo_id, netzbetreiber, messtechnik, version)
            values (:id, :mandant, :malo, '9900000000029', 'UNBEKANNT', 0)
            """)
        .param("id", marktlokation)
        .param("mandant", MANDANT)
        .param("malo", malo.id())
        .update();
    jdbc.sql(
            """
            insert into prozesse.belieferung
              (id, mandant_id, marktlokation_id, kundennummer, beginn, status, version)
            values (:id, :mandant, :marktlokation, 'K', date '2025-01-01', 'GEPLANT', 0)
            """)
        .param("id", belieferung)
        .param("mandant", MANDANT)
        .param("marktlokation", marktlokation)
        .update();
    jdbc.sql(
            """
            insert into prozesse.vorgang
              (id, mandant_id, art, status, marktlokation_id, gegenpartei, zuordnungsbeginn,
               vorgangsnummer, schrittnummer, abgeschlossen, kundennummer, antwort_quittiert,
               angelegt_um, geaendert_um, version)
            values (:id, :mandant, 'LIEFERBEGINN', 'ANGELEGT', :marktlokation, '9900000000029',
                    date '2026-12-01', :nummer, 0, false, 'K', false, now(), now(), 0)
            """)
        .param("id", vorgang)
        .param("mandant", MANDANT)
        .param("marktlokation", marktlokation)
        .param("nummer", nummer)
        .update();
    jdbc.sql(
            """
            insert into prozesse.vorgang
              (id, mandant_id, art, status, marktlokation_id, gegenpartei, zuordnungsbeginn,
               vorgangsnummer, schrittnummer, abgeschlossen, uebertragungstag_anmeldung,
               anfrage_eingegangen_um, messtechnik, entscheidung, entscheidung_code,
               antwort_quittiert, angelegt_um, geaendert_um, version)
            values (:id, :mandant, 'LIEFERENDE', 'ANTWORT_OFFEN', :marktlokation, '9900000000029',
                    date '2026-12-01', :nummer, 0, false, date '2026-11-23', now(), 'UNBEKANNT',
                    'ZUSTIMMUNG', 'A36', false, now(), now(), 0)
            """)
        .param("id", UUID.randomUUID())
        .param("mandant", MANDANT)
        .param("marktlokation", marktlokation)
        .param("nummer", nummer + "E")
        .update();
    jdbc.sql(
            """
            insert into prozesse.vorgang_schritt
              (id, mandant_id, vorgang_id, nummer, ereignis, von_status, nach_status, ergebnis,
               details, zeitpunkt)
            values (:id, :mandant, :vorgang, 1, 'VERSENDET', 'ANGELEGT', 'GESENDET', 'WEITER',
                    '{}', now())
            """)
        .param("id", UUID.randomUUID())
        .param("mandant", MANDANT)
        .param("vorgang", vorgang)
        .update();
    jdbc.sql(
            """
            insert into prozesse.frist
              (id, mandant_id, vorgang_id, schrittnummer, art, faellig_um, status, version)
            values (:id, :mandant, :vorgang, 0, 'VERSAND', now() - interval '1 day', 'OFFEN', 0)
            """)
        .param("id", frist)
        .param("mandant", MANDANT)
        .param("vorgang", vorgang)
        .update();
    jdbc.sql(
            """
            insert into prozesse.vorgang_referenz (mandant_id, vorgang_id, art, partner, wert)
            values (:mandant, :vorgang, 'VORGANGSNUMMER_EIGEN', '', :nummer)
            """)
        .param("mandant", MANDANT)
        .param("vorgang", vorgang)
        .param("nummer", nummer)
        .update();
    jdbc.sql(
            """
            insert into prozesse.eingang_verarbeitet (mandant_id, nachricht_id, vorgangsnummer, verarbeitet_um)
            values (:mandant, :nachricht, 'NB-1', now())
            """)
        .param("mandant", MANDANT)
        .param("nachricht", nachricht)
        .update();
    jdbc.sql(
            """
            insert into prozesse.api_anfrage (mandant_id, schluessel, inhalt_sha256, vorgang_id, angelegt_um)
            values (:mandant, :schluessel, 'fremd', :vorgang, now())
            """)
        .param("mandant", MANDANT)
        .param("schluessel", nachricht.toString())
        .param("vorgang", vorgang)
        .update();
    fremd = new Bestand(malo, marktlokation, belieferung, vorgang, nummer, frist, nachricht);
  }

  @Test
  void jedeRepositorymethodeSiehtNurDenEigenenMandanten() {
    var tabelle = repositorymethoden();
    var methoden = repositorymethodenImKontext();

    assertThat(tabelle.keySet()).containsExactlyInAnyOrderElementsOf(methoden);
    tabelle.forEach(
        (methode, aufruf) -> Mandantenkontext.mit(ANDERER_MANDANT, () -> aufruf.accept(fremd)));
  }

  @Test
  void jdbcZugriffeNehmenDenMandantenAlsParameter() {
    var tabelle = jdbcZugriffe();

    assertThat(tabelle.keySet()).containsExactlyInAnyOrderElementsOf(jdbcMethodenImKontext());
    tabelle.forEach((methode, aufruf) -> aufruf.accept(fremd));
  }

  @Test
  void ohneMandantIstNichtsSichtbarUndNichtsSchreibbar() {
    Optional<VorgangEntity> ohne = transaktion.execute(_ -> vorgaenge.findById(fremd.vorgang()));
    assertThat(ohne).isEmpty();
    var fehler =
        catchThrowable(() ->
            transaktion.executeWithoutResult(_ ->
                marktlokationen.save(
                    new MarktlokationEntity(
                        UUID.randomUUID(), neueMalo().id(), "9900000000029", "IMS"))));

    assertThat(fehler).isNotNull();
  }

  private void schreibenAendertNichts(Runnable schreiben, String tabelle, UUID id) {
    var vorher = zeile(tabelle, id);
    catchThrowable(() -> transaktion.executeWithoutResult(_ -> schreiben.run()));
    assertThat(zeile(tabelle, id)).isEqualTo(vorher);
  }

  private String zeile(String tabelle, UUID id) {
    return jdbc.sql("select row_to_json(t)::text from prozesse." + tabelle + " t where id = :id")
        .param("id", id)
        .query(String.class)
        .single();
  }

  private String fingerabdruck(String schluessel, String mandant) {
    return jdbc.sql(
            "select inhalt_sha256 from prozesse.api_anfrage"
                + " where schluessel = :schluessel and mandant_id = :mandant")
        .param("schluessel", schluessel)
        .param("mandant", mandant)
        .query(String.class)
        .single();
  }

  private long schritteVon(UUID vorgang, String mandant) {
    return jdbc.sql(
            "select count(*) from prozesse.vorgang_schritt where vorgang_id = :vorgang and mandant_id = :mandant")
        .param("vorgang", vorgang)
        .param("mandant", mandant)
        .query(Long.class)
        .single();
  }

  private long referenzVon(String wert, String mandant) {
    return jdbc.sql(
            "select count(*) from prozesse.vorgang_referenz where wert = :wert and mandant_id = :mandant")
        .param("wert", wert)
        .param("mandant", mandant)
        .query(Long.class)
        .single();
  }

  private List<String> repositorymethodenImKontext() {
    return kontext.getBeansOfType(Repository.class).values().stream()
        .flatMap(bean -> Arrays.stream(bean.getClass().getInterfaces()))
        .filter(Repository.class::isAssignableFrom)
        .filter(schnittstelle -> schnittstelle.getPackageName().startsWith("de.dmnsoftware.mako"))
        .distinct()
        .flatMap(schnittstelle ->
            Arrays.stream(schnittstelle.getDeclaredMethods())
                .map(methode -> schnittstelle.getSimpleName() + "#" + methode.getName()))
        .collect(Collectors.toList());
  }

  private List<String> jdbcMethodenImKontext() {
    return Arrays.stream(kontext.getBeanDefinitionNames())
        .map(kontext::getType)
        .filter(typ -> typ != null)
        .map(ClassUtils::getUserClass)
        .filter(typ -> typ.getPackageName().startsWith("de.dmnsoftware.mako.prozesse"))
        .filter(typ ->
            Arrays.stream(typ.getDeclaredFields())
                .anyMatch(feld -> feld.getType() == JdbcClient.class))
        .flatMap(typ ->
            Arrays.stream(typ.getDeclaredMethods())
                .filter(methode -> Modifier.isPublic(methode.getModifiers()))
                .map(Method::getName)
                .map(name -> typ.getSimpleName() + "#" + name))
        .collect(Collectors.toList());
  }
}
