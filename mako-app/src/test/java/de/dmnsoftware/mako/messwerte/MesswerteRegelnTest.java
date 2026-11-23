package de.dmnsoftware.mako.messwerte;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Set;
import java.util.TimeZone;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.batch.infrastructure.item.ItemReader;
import org.springframework.jdbc.core.simple.JdbcClient;

class MesswerteRegelnTest {

  private static final String MESSWERTE = "de.dmnsoftware.mako.messwerte..";

  private static final Set<String> GLEITKOMMA =
      Set.of("double", "float", Double.class.getName(), Float.class.getName());

  private static final ArchRule KEINE_GLEITKOMMAZAHLEN =
      noClasses()
          .that()
          .resideInAPackage(MESSWERTE)
          .should(rechnenMitGleitkommazahlen())
          .because("Messwerte sind numeric, gerechnet wird mit BigDecimal");

  private static final ArchRule KEINE_ORTSZEIT_OHNE_ZONE =
      noClasses()
          .that()
          .resideInAPackage(MESSWERTE)
          .should()
          .dependOnClassesThat()
          .belongToAnyOf(LocalDateTime.class)
          .because("innen gilt UTC, Berlin nur über ZoneId Europe/Berlin oder Stromtag");

  private static final ArchRule KEINE_ZONE_DER_JVM =
      noClasses()
          .that()
          .resideInAPackage(MESSWERTE)
          .should()
          .callMethod(ZoneId.class, "systemDefault")
          .orShould()
          .callMethod(TimeZone.class, "getDefault");

  private static final ArchRule JDBC_NUR_IN_DER_PERSISTENZ =
      noClasses()
          .that()
          .resideInAPackage(MESSWERTE)
          .and()
          .resideOutsideOfPackage("..messwerte.internal.adapter.persistenz..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("org.springframework.jdbc..", "java.sql..", "javax.sql..");

  private static final ArchRule KEIN_JPA =
      noClasses()
          .that()
          .resideInAPackage(MESSWERTE)
          .should()
          .dependOnClassesThat()
          .resideInAPackage("jakarta.persistence..");

  private static final ArchRule BATCH_NUR_IM_BATCHADAPTER =
      noClasses()
          .that()
          .resideInAPackage(MESSWERTE)
          .and()
          .resideOutsideOfPackage("..messwerte.internal.adapter.batch..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.springframework.batch..");

  private static final JavaClasses MESSWERTE_KLASSEN =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("de.dmnsoftware.mako.messwerte");

  static final class MitDouble {
    double wert(BigDecimal menge) {
      return menge.doubleValue();
    }
  }

  static final class MitFloatFeld {
    private final Float faktor = 1.5f;
  }

  static final class MitOrtszeit {
    Object jetzt() {
      return LocalDateTime.of(2026, 11, 23, 8, 15);
    }
  }

  static final class MitJvmZone {
    Object zone() {
      return ZoneId.systemDefault();
    }
  }

  static final class MitJdbc {
    private final JdbcClient jdbc;

    MitJdbc(JdbcClient jdbc) {
      this.jdbc = jdbc;
    }
  }

  @Entity
  static final class MitEntity {}

  static final class MitBatch implements ItemReader<String> {
    @Override
    public String read() {
      return null;
    }
  }

  static Stream<ArchRule> regeln() {
    return Stream.of(
        KEINE_GLEITKOMMAZAHLEN,
        KEINE_ORTSZEIT_OHNE_ZONE,
        KEINE_ZONE_DER_JVM,
        JDBC_NUR_IN_DER_PERSISTENZ,
        KEIN_JPA,
        BATCH_NUR_IM_BATCHADAPTER);
  }

  static Stream<Arguments> verstoesse() {
    return Stream.of(
        Arguments.of(KEINE_GLEITKOMMAZAHLEN, MitDouble.class),
        Arguments.of(KEINE_GLEITKOMMAZAHLEN, MitFloatFeld.class),
        Arguments.of(KEINE_ORTSZEIT_OHNE_ZONE, MitOrtszeit.class),
        Arguments.of(KEINE_ZONE_DER_JVM, MitJvmZone.class),
        Arguments.of(JDBC_NUR_IN_DER_PERSISTENZ, MitJdbc.class),
        Arguments.of(KEIN_JPA, MitEntity.class),
        Arguments.of(BATCH_NUR_IM_BATCHADAPTER, MitBatch.class));
  }

  @ParameterizedTest
  @MethodSource("regeln")
  void messwerteHaltenDieRegelEin(ArchRule regel) {
    regel.check(MESSWERTE_KLASSEN);
  }

  @ParameterizedTest
  @MethodSource("verstoesse")
  void regelErkenntDenVerstoss(ArchRule regel, Class<?> verstoss) {
    var klassen = new ClassFileImporter().importClasses(verstoss);

    assertThatThrownBy(() -> regel.check(klassen))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining(verstoss.getName());
  }

  private static ArchCondition<JavaClass> rechnenMitGleitkommazahlen() {
    return new ArchCondition<>("mit double oder float rechnen") {
      @Override
      public void check(JavaClass klasse, ConditionEvents ereignisse) {
        var felder =
            klasse.getFields().stream()
                .filter(feld -> GLEITKOMMA.contains(feld.getRawType().getName()))
                .map(feld -> feld.getFullName());
        var signaturen =
            klasse.getCodeUnits().stream()
                .filter(einheit ->
                    GLEITKOMMA.contains(einheit.getRawReturnType().getName())
                        || einheit.getRawParameterTypes().stream()
                            .anyMatch(typ -> GLEITKOMMA.contains(typ.getName())))
                .map(einheit -> einheit.getFullName());
        var aufrufe =
            klasse.getCodeUnitCallsFromSelf().stream()
                .filter(aufruf ->
                    GLEITKOMMA.contains(aufruf.getTarget().getRawReturnType().getName())
                        || aufruf.getTarget().getRawParameterTypes().stream()
                            .anyMatch(typ -> GLEITKOMMA.contains(typ.getName())))
                .map(aufruf -> aufruf.getDescription());
        Stream.of(felder, signaturen, aufrufe)
            .flatMap(fund -> fund)
            .forEach(fund ->
                ereignisse.add(
                    SimpleConditionEvent.satisfied(klasse, klasse.getName() + ": " + fund)));
      }
    };
  }
}
