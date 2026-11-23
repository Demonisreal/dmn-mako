package de.dmnsoftware.mako.messwerte;

import static org.assertj.core.api.Assertions.assertThat;

import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.messwerte.api.Abweisungsgrund;
import de.dmnsoftware.mako.messwerte.api.ImportierteZeitreihe;
import de.dmnsoftware.mako.messwerte.api.MesswertUnplausibel;
import de.dmnsoftware.mako.messwerte.api.Messwertart;
import de.dmnsoftware.mako.messwerte.api.MesswerteImportiert;
import de.dmnsoftware.mako.messwerte.api.MesswertlieferungAbgewiesen;
import de.dmnsoftware.mako.messwerte.api.Plausibilitaetsregel;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.modulith.events.core.EventSerializer;
import org.springframework.util.ClassUtils;

class MesswertereignisSerialisierungTest {

  private static final Instant JETZT = Instant.parse("2026-11-23T08:15:00Z");
  private static final Instant TAG = Instant.parse("2026-11-21T23:00:00Z");

  private static final ApplicationContextRunner KONTEXT =
      new ApplicationContextRunner()
          .withConfiguration(
              AutoConfigurations.of(
                  JacksonAutoConfiguration.class,
                  ClassUtils.resolveClassName(
                      "org.springframework.modulith.events.jackson.JacksonEventSerializationConfiguration",
                      null)));

  static Stream<Object> ereignisse() {
    var kennungen = new Testkennungen(13025);
    var mandant = kennungen.codenummer().id();
    var malo = kennungen.malo().id();
    var melo = kennungen.melo().id();
    return Stream.of(
        new MesswerteImportiert(
            UUID.randomUUID(),
            mandant,
            UUID.randomUUID(),
            malo,
            Messwertart.LASTGANG,
            JETZT,
            true,
            JETZT.plusSeconds(60),
            List.of(
                new ImportierteZeitreihe(
                    "1-1:1.29.0", Optional.empty(), TAG, TAG.plusSeconds(86_400), 96, true),
                new ImportierteZeitreihe(
                    "1-1:2.29.0", Optional.empty(), TAG, TAG.plusSeconds(86_400), 96, false))),
        new MesswerteImportiert(
            UUID.randomUUID(),
            mandant,
            UUID.randomUUID(),
            melo,
            Messwertart.ZAEHLERSTAND,
            JETZT,
            false,
            JETZT,
            List.of(
                new ImportierteZeitreihe(
                    "1-1:1.8.1", Optional.of("1ESY1160123456"), TAG, TAG, 1, true))),
        new MesswertUnplausibel(
            UUID.randomUUID(),
            mandant,
            42,
            Optional.of(UUID.randomUUID()),
            malo,
            "1-1:1.29.0",
            Plausibilitaetsregel.AUSREISSER,
            TAG,
            TAG.plusSeconds(900),
            1,
            JETZT,
            false),
        new MesswertUnplausibel(
            UUID.randomUUID(),
            mandant,
            43,
            Optional.empty(),
            malo,
            "1-1:1.29.0",
            Plausibilitaetsregel.LUECKE,
            TAG,
            TAG.plusSeconds(3600),
            4,
            JETZT,
            true),
        new MesswertlieferungAbgewiesen(
            UUID.randomUUID(),
            mandant,
            UUID.randomUUID(),
            Abweisungsgrund.VERSION_WIDERSPRUECHLICH,
            Optional.of(UUID.randomUUID())),
        new MesswertlieferungAbgewiesen(
            UUID.randomUUID(),
            mandant,
            UUID.randomUUID(),
            Abweisungsgrund.TECHNISCH,
            Optional.empty()));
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
