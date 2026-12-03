package de.dmnsoftware.mako.wechsel;

import static org.awaitility.Awaitility.await;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.kalender.Werktagskalender;
import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.internal.application.Anmeldung;
import de.dmnsoftware.mako.prozesse.internal.application.Fristenlauf;
import de.dmnsoftware.mako.prozesse.internal.application.LieferbeginnAnlegen;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Kundenart;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Wechselgrund;
import de.dmnsoftware.mako.transport.internal.application.DateienAbholen;
import de.dmnsoftware.mako.wechsel.Marktsimulator.Netzlokation;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistrar;

@TestConfiguration(proxyBeanMethods = false)
public class Lieferantenwechselumgebung {

  public static final MarktpartnerId WIR = new MarktpartnerId("9900000000011", Vergabestelle.BDEW);
  public static final MarktpartnerId NETZBETREIBER =
      new MarktpartnerId("9900000000029", Vergabestelle.BDEW);
  public static final MarktpartnerId FREMDLIEFERANT = new Testkennungen(7).codenummer();

  private static final Path AUSTAUSCH = austausch();
  private static final Duration GEDULD = Duration.ofSeconds(30);
  private static final String VORGANG =
      """
      select v.id, v.status, v.entscheidung_code, v.antwort_quittiert, v.zuordnungsende
      from prozesse.vorgang v
      """;

  public record Lokation(
      MaloId malo, MeloId melo, LocalDate seit, Optional<LocalDate> vertragsbindungBis) {}

  public record Vorgangsstand(
      UUID id, String status, String entscheidung, boolean quittiert, Optional<LocalDate> ende) {}

  public record Klaerfall(
      String ursache, String prioritaet, String bezugsart, UUID bezug, Optional<String> code) {}

  public record Antwort(
      String nachrichtentyp, String ergebnis, String art, List<String> fehlercodes) {}

  private final DateienAbholen abholen;
  private final LieferbeginnAnlegen lieferbeginn;
  private final Fristenlauf fristenlauf;
  private final Werktagskalender kalender;
  private final VerstellbareUhr uhr;
  private final JdbcClient jdbc;

  Lieferantenwechselumgebung(
      DateienAbholen abholen,
      LieferbeginnAnlegen lieferbeginn,
      Fristenlauf fristenlauf,
      Werktagskalender kalender,
      VerstellbareUhr uhr,
      JdbcClient jdbc) {
    this.abholen = abholen;
    this.lieferbeginn = lieferbeginn;
    this.fristenlauf = fristenlauf;
    this.kalender = kalender;
    this.uhr = uhr;
    this.jdbc = jdbc;
  }

  @Bean
  @Primary
  static VerstellbareUhr verstellbareUhr() {
    return new VerstellbareUhr(Instant.parse("2026-11-03T09:00:00Z"));
  }

  @Bean
  static DynamicPropertyRegistrar austauschverzeichnis() {
    return registry -> registry.add("mako.transport.verzeichnis", AUSTAUSCH::toString);
  }

  public VerstellbareUhr uhr() {
    return uhr;
  }

  public Marktsimulator starten(Instant jetzt, Lokation... belieferte) {
    for (var lokation : belieferte) {
      beliefern(lokation);
    }
    return simulator(
        jetzt,
        Stream.of(belieferte)
            .map(lokation ->
                new Netzlokation(
                    lokation.malo(), lokation.melo(), Optional.of(WIR), lokation.seit()))
            .toList());
  }

  public Marktsimulator startenZurAnmeldung(
      Instant jetzt, MaloId malo, MeloId melo, Optional<MarktpartnerId> bisheriger) {
    return simulator(
        jetzt, List.of(new Netzlokation(malo, melo, bisheriger, LocalDate.of(2025, 1, 1))));
  }

  public UUID anmelden(MaloId malo, LocalDate beginn) {
    return Mandantenkontext.mit(
        WIR.id(),
        () ->
            lieferbeginn.anlegen(
                new Anmeldung(
                    malo.id(),
                    NETZBETREIBER.id(),
                    beginn,
                    Wechselgrund.WECHSEL,
                    Kundenart.HAUSHALT,
                    "K-" + malo.id(),
                    Testnachrichten.KUNDE,
                    Testnachrichten.ANSCHRIFT,
                    Optional.empty(),
                    Testnachrichten.BILANZKREIS)));
  }

  public int abholen() {
    return abholen.abholen();
  }

  public int fristenlauf() {
    return fristenlauf.durchlaufen();
  }

  public Vorgangsstand warteAuf(MaloId malo, String status) {
    return warten(() -> lieferende(malo), vorgang -> vorgang.status().equals(status));
  }

  public Vorgangsstand warteAuf(UUID id, String status) {
    return warten(() -> vorgang(id), vorgang -> vorgang.status().equals(status));
  }

  public Vorgangsstand warteAufQuittung(MaloId malo) {
    return warten(() -> lieferende(malo), Vorgangsstand::quittiert);
  }

  public void warteAufRuhe() {
    await()
        .atMost(GEDULD)
        .until(() ->
            jdbc.sql(
                        "select count(*) from ereignisse.event_publication where completion_date is null")
                    .query(Long.class)
                    .single()
                == 0);
  }

  public Klaerfall warteAufKlaerfall(String ursache) {
    return await()
        .atMost(GEDULD)
        .until(
            () -> klaerfaelle().stream().filter(fall -> fall.ursache().equals(ursache)).findFirst(),
            Optional::isPresent)
        .orElseThrow();
  }

  public Antwort warteAufAntwort(String nachrichtentyp, String art) {
    return await()
        .atMost(GEDULD)
        .until(
            () ->
                antworten().stream()
                    .filter(antwort -> antwort.nachrichtentyp().equals(nachrichtentyp))
                    .filter(antwort -> antwort.art().equals(art))
                    .findFirst(),
            Optional::isPresent)
        .orElseThrow();
  }

  public Optional<Vorgangsstand> lieferende(MaloId malo) {
    return jdbc.sql(
            VORGANG
                + """
                join prozesse.marktlokation m on m.id = v.marktlokation_id
                where m.malo_id = :malo and v.art = 'LIEFERENDE'
                """)
        .param("malo", malo.id())
        .query(Lieferantenwechselumgebung::vorgangsstand)
        .optional();
  }

  public Optional<Vorgangsstand> vorgang(UUID id) {
    return jdbc.sql(VORGANG + "where v.id = :id")
        .param("id", id)
        .query(Lieferantenwechselumgebung::vorgangsstand)
        .optional();
  }

  public List<String> statusfolge(UUID vorgang) {
    return jdbc.sql(
            """
            select nach_status from prozesse.vorgang_schritt
            where vorgang_id = :vorgang and ergebnis = 'WEITER'
            order by nummer
            """)
        .param("vorgang", vorgang)
        .query(String.class)
        .list();
  }

  public Map<String, String> fristen(UUID vorgang) {
    return jdbc
        .sql("select art, status from prozesse.frist where vorgang_id = :vorgang")
        .param("vorgang", vorgang)
        .query((zeile, nummer) -> Map.entry(zeile.getString("art"), zeile.getString("status")))
        .list()
        .stream()
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
  }

  public List<Klaerfall> klaerfaelle() {
    return jdbc.sql(
            "select ursache, prioritaet, bezug_art, bezug_id, code from klaerfall.klaerfall")
        .query((zeile, nummer) ->
            new Klaerfall(
                zeile.getString("ursache"),
                zeile.getString("prioritaet"),
                zeile.getString("bezug_art"),
                zeile.getObject("bezug_id", UUID.class),
                Optional.ofNullable(zeile.getString("code"))))
        .list();
  }

  public List<Antwort> antworten() {
    return jdbc.sql(
            """
            select p.nachrichtentyp, p.ergebnis, a.art, a.fehlercodes
            from pruefung.antwort a
            join pruefung.pruefergebnis p on p.id = a.pruefergebnis_id
            """)
        .query((zeile, nummer) ->
            new Antwort(
                zeile.getString("nachrichtentyp"),
                zeile.getString("ergebnis"),
                zeile.getString("art"),
                List.of((String[]) zeile.getArray("fehlercodes").getArray())))
        .list();
  }

  public Optional<LocalDate> belieferungsende(MaloId malo) {
    return jdbc.sql(
            """
            select b.ende from prozesse.belieferung b
            join prozesse.marktlokation m on m.id = b.marktlokation_id
            where m.malo_id = :malo and b.status <> 'STORNIERT'
            """)
        .param("malo", malo.id())
        .query((zeile, nummer) -> Optional.ofNullable(zeile.getObject("ende", LocalDate.class)))
        .single();
  }

  private Marktsimulator simulator(Instant jetzt, List<Netzlokation> lokationen) {
    leeren(AUSTAUSCH);
    uhr.stellen(jetzt);
    return new Marktsimulator(
        AUSTAUSCH.resolve("netz"),
        WIR.id(),
        NETZBETREIBER.id(),
        FREMDLIEFERANT.id(),
        lokationen,
        kalender,
        uhr);
  }

  private static Vorgangsstand warten(
      Callable<Optional<Vorgangsstand>> stand, Predicate<Vorgangsstand> erreicht) {
    return await()
        .atMost(GEDULD)
        .until(stand, vorgang -> vorgang.filter(erreicht).isPresent())
        .orElseThrow();
  }

  private static Vorgangsstand vorgangsstand(ResultSet zeile, int nummer) throws SQLException {
    return new Vorgangsstand(
        zeile.getObject("id", UUID.class),
        zeile.getString("status"),
        zeile.getString("entscheidung_code"),
        zeile.getBoolean("antwort_quittiert"),
        Optional.ofNullable(zeile.getObject("zuordnungsende", LocalDate.class)));
  }

  private void beliefern(Lokation lokation) {
    var marktlokation = UUID.randomUUID();
    jdbc.sql(
            """
            insert into prozesse.marktlokation
              (id, mandant_id, malo_id, netzbetreiber, messstellenbetreiber, melo_ids, messtechnik,
               version)
            values (:id, :mandant, :malo, :nb, :nb, array[:melo], 'IMS', 0)
            """)
        .param("id", marktlokation)
        .param("mandant", WIR.id())
        .param("malo", lokation.malo().id())
        .param("nb", NETZBETREIBER.id())
        .param("melo", lokation.melo().id())
        .update();
    jdbc.sql(
            """
            insert into prozesse.belieferung
              (id, mandant_id, marktlokation_id, kundennummer, beginn, vertragsbindung_bis, status,
               version)
            values (:id, :mandant, :marktlokation, :kunde, :beginn, :bindung, 'GEPLANT', 0)
            """)
        .param("id", UUID.randomUUID())
        .param("mandant", WIR.id())
        .param("marktlokation", marktlokation)
        .param("kunde", "K-" + lokation.malo().id())
        .param("beginn", lokation.seit())
        .param("bindung", lokation.vertragsbindungBis().orElse(null))
        .update();
  }

  private static Path austausch() {
    try {
      return Files.createTempDirectory(Files.createDirectories(Path.of("target")), "austausch");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void leeren(Path verzeichnis) {
    try (var pfade = Files.walk(verzeichnis)) {
      for (var pfad : pfade.sorted(Comparator.reverseOrder()).toList()) {
        if (!pfad.equals(verzeichnis)) {
          Files.delete(pfad);
        }
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
