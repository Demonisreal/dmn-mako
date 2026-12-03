package de.dmnsoftware.mako.edifact;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.interchange.Nachrichtenkennung;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.interchange.Uebermittlungsstatus;
import de.dmnsoftware.edifact.nachricht.Aperak;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Ebene;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.edifact.api.Abbruchgrund;
import de.dmnsoftware.mako.edifact.api.AntwortdateiZumVersand;
import de.dmnsoftware.mako.edifact.api.ContrlEmpfangen;
import de.dmnsoftware.mako.edifact.api.ContrlZumVersand;
import de.dmnsoftware.mako.edifact.api.GeleseneNachricht;
import de.dmnsoftware.mako.edifact.api.GelesenerGeschaeftsvorfall;
import de.dmnsoftware.mako.edifact.api.InterchangeAbgebrochen;
import de.dmnsoftware.mako.edifact.api.InterchangeGelesen;
import de.dmnsoftware.mako.edifact.api.InterchangeUnlesbar;
import de.dmnsoftware.mako.edifact.api.NachrichtVersendet;
import de.dmnsoftware.mako.edifact.api.NachrichtZumVersand;
import de.dmnsoftware.mako.edifact.api.Syntaxbefund;
import de.dmnsoftware.mako.edifact.api.Umschlag;
import de.dmnsoftware.mako.edifact.api.Unb;
import de.dmnsoftware.mako.edifact.api.UtilmdZumVersand;
import de.dmnsoftware.mako.transport.api.DateiAbgewiesen;
import de.dmnsoftware.mako.transport.api.DateiEmpfangen;
import de.dmnsoftware.mako.transport.api.DateiVersendet;
import de.dmnsoftware.mako.transport.api.DateiZumVersand;
import de.dmnsoftware.mako.transport.api.Kanal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.modulith.events.core.EventSerializer;
import org.springframework.util.ClassUtils;
import tools.jackson.databind.json.JsonMapper;

class EreignisSerialisierungTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:00Z");

  private static final ApplicationContextRunner KONTEXT =
      new ApplicationContextRunner()
          .withInitializer(kontext ->
              AutoConfigurationPackages.register(
                  (BeanDefinitionRegistry) kontext.getBeanFactory(), "de.dmnsoftware.mako"))
          .withConfiguration(
              AutoConfigurations.of(
                  JacksonAutoConfiguration.class,
                  ClassUtils.resolveClassName(
                      "org.springframework.modulith.events.jackson.JacksonEventSerializationConfiguration",
                      null)));

  static Stream<Object> ereignisse() {
    var kennungen = new Testkennungen(17);
    var netzbetreiber = kennungen.codenummer();
    var lieferant = kennungen.codenummer();
    var nachrichten = new Testnachrichten(JETZT);
    var kopf =
        new Interchangekopf(netzbetreiber, lieferant, JETZT, "REF1", Optional.of("TL"), true);
    var unb = new Unb.Gelesen(kopf, kopf.alsUnb());
    var interchange = UUID.randomUUID();
    var eingang = UUID.randomUUID();
    var befundInNachricht =
        new Syntaxbefund(
            Grund.WERT_UNGUELTIG,
            Ebene.UCD,
            7,
            "LOC",
            3,
            1,
            Optional.of(
                new Syntaxbefund.Nachrichtenbezug(
                    "N1", Datenelement.of("UTILMD", "D", "11A", "UN", "S2.2"), 6)));
    var befundImUnb =
        new Syntaxbefund(
            Grund.EMPFAENGER_FALSCH,
            Ebene.UCI,
            1,
            "UNB",
            4,
            1,
            Optional.<Syntaxbefund.Nachrichtenbezug>empty());
    var umschlag = new Umschlag(lieferant, new Contrl.Partnerangabe("9900000000001", "500"));
    var contrl =
        new Contrl(
            new Nachrichtenkopf(
                "C1",
                Nachrichtenkennung.CONTRL,
                Optional.of("Z1"),
                Optional.of(new Uebermittlungsstatus(1, Optional.of("C")))),
            new Contrl.Uebertragungsdateiantwort(
                "REF1",
                umschlag.empfaenger(),
                Contrl.Partnerangabe.aus(lieferant),
                Contrl.Aktion.ZURUECKGEWIESEN,
                OptionalInt.empty(),
                Optional.empty(),
                Optional.empty()),
            List.of(
                new Contrl.Nachrichtenantwort(
                    "N1",
                    Datenelement.of("UTILMD", "D", "11A", "UN", "S2.2"),
                    Contrl.Aktion.ZURUECKGEWIESEN,
                    OptionalInt.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    List.of(
                        new Contrl.Segmentfehler(
                            6,
                            OptionalInt.of(13),
                            List.of(
                                new Contrl.Datenelementfehler(
                                    12, new Contrl.Fehlerstelle(3, OptionalInt.of(1)))))))));
    var bezug =
        nachrichten.anmeldung(
            lieferant, netzbetreiber, kennungen.malo(), Instant.parse("2026-12-31T23:00:00Z"));
    var fehlermeldung =
        nachrichten.fehlermeldung(bezug, "REF1", JETZT, lieferant, netzbetreiber, "Z29");
    var mitFehlerort =
        new Aperak(
            fehlermeldung.kopf(),
            fehlermeldung.dokumentenname(),
            fehlermeldung.dokumentennummer(),
            fehlermeldung.nachrichtendatum(),
            fehlermeldung.bezugDatenaustausch(),
            fehlermeldung.bezugsdatum(),
            Optional.of("D1"),
            Optional.of("V1"),
            fehlermeldung.absender(),
            fehlermeldung.empfaenger(),
            List.of(
                new Aperak.Anwendungsfehler(
                    "Z29", "N1", "D1", Optional.of("V1"), List.of("Beginn zum", "DTM+92"))));
    var anmeldung = nachrichten.anmeldung(lieferant, netzbetreiber, kennungen.malo(), JETZT);
    return Stream.of(
        new DateiEmpfangen(eingang, "demo", JETZT, 1234, "a".repeat(64)),
        new DateiZumVersand(
            UUID.randomUUID(),
            "demo",
            "9900000000029",
            "CONTRL__1_2_20261123_1.txt",
            "UNB+'".getBytes(StandardCharsets.ISO_8859_1)),
        new InterchangeGelesen(
            interchange,
            eingang,
            "demo",
            JETZT,
            unb,
            false,
            List.of(
                new GeleseneNachricht(
                    UUID.randomUUID(),
                    1,
                    Nachrichtenkennung.UTILMD,
                    "N1",
                    List.of(
                        new GelesenerGeschaeftsvorfall.Vorgang(1, "V1", Optional.of("55002")),
                        new GelesenerGeschaeftsvorfall.Vorgang(2, "V2", Optional.empty()))),
                new GeleseneNachricht(
                    UUID.randomUUID(),
                    2,
                    Nachrichtenkennung.MSCONS,
                    "N2",
                    List.of(
                        new GelesenerGeschaeftsvorfall.GanzeNachricht(1, Optional.of("13025")))))),
        new InterchangeUnlesbar(
            interchange,
            eingang,
            "demo",
            JETZT,
            unb,
            List.of(befundInNachricht),
            Optional.of("UTILMD")),
        new InterchangeUnlesbar(
            interchange,
            eingang,
            "demo",
            JETZT,
            new Unb.Roh(kopf.alsUnb()),
            List.of(befundImUnb),
            Optional.empty()),
        new InterchangeUnlesbar(
            interchange,
            eingang,
            "demo",
            JETZT,
            new Unb.Unbrauchbar("kein lesbares UNB"),
            List.of(),
            Optional.empty()),
        new InterchangeAbgebrochen(
            interchange, eingang, "demo", JETZT, Abbruchgrund.NACHRICHT_ZU_GROSS),
        ContrlZumVersand.aus(UUID.randomUUID(), "demo", umschlag, contrl, JETZT),
        AntwortdateiZumVersand.aus(
            UUID.randomUUID(), "demo", umschlag, List.of(fehlermeldung, mitFehlerort), JETZT),
        new DateiEmpfangen(
            eingang,
            "demo",
            JETZT,
            1234,
            "a".repeat(64),
            Optional.of(new Kanal("netzbetreiber", Set.of(netzbetreiber.id())))),
        new DateiVersendet(UUID.randomUUID(), "demo", "UTILMD__1_2_20261123_1.txt", JETZT),
        new DateiAbgewiesen(
            UUID.randomUUID(), eingang, "demo", "netzbetreiber", "netzbetreiber/x.txt", 99, JETZT),
        new InterchangeAbgebrochen(
            interchange, eingang, "demo", JETZT, Abbruchgrund.ABSENDER_NICHT_IM_KANAL),
        new NachrichtVersendet(
            UUID.randomUUID(), "demo", interchange, "4711", "UTILMD__1_2_20261123_4711.txt", JETZT),
        new ContrlEmpfangen(
            interchange, "demo", UUID.randomUUID(), "4711", Contrl.Aktion.ZURUECKGEWIESEN, JETZT),
        UtilmdZumVersand.aus(UUID.randomUUID(), "demo", umschlag, anmeldung, JETZT),
        UtilmdZumVersand.aus(
            UUID.randomUUID(), "demo", umschlag, mitBeteiligten(anmeldung), JETZT));
  }

  private static Utilmd mitBeteiligten(Utilmd utilmd) {
    var vorgang = utilmd.vorgaenge().getFirst();
    return new Utilmd(
        utilmd.kopf(),
        utilmd.kategorie(),
        utilmd.dokumentennummer(),
        utilmd.nachrichtendatum(),
        utilmd.absender(),
        utilmd.empfaenger(),
        List.of(
            new Utilmd.Vorgang(
                vorgang.vorgangsnummer(),
                vorgang.pruefidentifikator(),
                vorgang.beginn(),
                vorgang.ende(),
                vorgang.uebertragungstagAnmeldung(),
                vorgang.lieferbeginnInBearbeitung(),
                vorgang.naechsteBearbeitung(),
                vorgang.transaktionsgrund(),
                vorgang.antworten(),
                vorgang.antwortDesDritten(),
                vorgang.marktlokationen(),
                vorgang.messlokationen(),
                vorgang.bezugsvorgang(),
                vorgang.sequenzen(),
                List.of(
                    new Utilmd.Beteiligter.Marktpartner("VY", utilmd.empfaenger()),
                    new Utilmd.Beteiligter.Kunde(
                        "Z09",
                        new Utilmd.Name(List.of("Beispiel", "Erika"), "Z01"),
                        Optional.empty())))));
  }

  static Stream<Object> versandauftraege() {
    return ereignisse().filter(NachrichtZumVersand.class::isInstance);
  }

  @ParameterizedTest
  @MethodSource("versandauftraege")
  void versandauftragSpeichertNurDenFertigenEdifactText(Object ereignis) {
    KONTEXT.run(kontext -> {
      var gespeichert =
          JsonMapper.builder()
              .build()
              .readTree(kontext.getBean(EventSerializer.class).serialize(ereignis).toString());

      assertThat(gespeichert.propertyNames())
          .containsExactlyInAnyOrder("auftrag", "mandant", "umschlag", "edifact");
      assertThat(gespeichert.get("edifact").asString()).startsWith("UNB+UNOC:3+");
    });
  }

  @ParameterizedTest
  @MethodSource("ereignisse")
  void ereignisUeberlebtDieEventRegistry(Object ereignis) {
    KONTEXT.run(kontext -> {
      var serializer = kontext.getBean(EventSerializer.class);

      var gespeichert = serializer.serialize(ereignis);
      var gelesen = serializer.deserialize(gespeichert, ereignis.getClass());

      assertThat(gelesen).usingRecursiveComparison().isEqualTo(ereignis);
      assertThat(gelesen).isInstanceOf(ereignis.getClass());
    });
  }
}
