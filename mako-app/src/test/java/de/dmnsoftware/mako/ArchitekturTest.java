package de.dmnsoftware.mako;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.properties.CanBeAnnotated.Predicates.annotatedWith;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.name;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.core.domain.properties.HasParameterTypes.Predicates.rawParameterTypes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.onionArchitecture;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import archfixtures.beispiel.api.EreignisMitInterna;
import archfixtures.beispiel.api.VeraenderlichesEreignis;
import archfixtures.beispiel.intern.domain.DomainImFalschenPaket;
import archfixtures.beispiel.internal.adapter.AdapterMitEventInterna;
import archfixtures.beispiel.internal.adapter.AdapterMitFeldInjektion;
import archfixtures.beispiel.internal.adapter.AdapterMitJakartaTransaktion;
import archfixtures.beispiel.internal.adapter.AdapterMitSchreibend;
import archfixtures.beispiel.internal.adapter.AdapterMitTransaktion;
import archfixtures.beispiel.internal.adapter.JakartaTransaktionalerAdapter;
import archfixtures.beispiel.internal.adapter.TransaktionalerAdapter;
import archfixtures.beispiel.internal.adapter.persistenz.EntityOhneMandant;
import archfixtures.beispiel.internal.application.ApplicationMitAdapter;
import archfixtures.beispiel.internal.application.KontextImUnitTest;
import archfixtures.beispiel.internal.application.RollenTests;
import archfixtures.beispiel.internal.domain.DomainMitAdapter;
import archfixtures.beispiel.internal.domain.DomainMitClock;
import archfixtures.beispiel.internal.domain.DomainMitJpa;
import archfixtures.beispiel.internal.domain.DomainMitSystemuhr;
import archfixtures.beispiel.internal.domain.DomainMitSystemzeit;
import archfixtures.beispiel.internal.domain.DomainMitZeitzone;
import archfixtures.prozesse.internal.adapter.JdbcAusserhalbDerAusnahmen;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.GeneralCodingRules;
import jakarta.persistence.Entity;
import java.time.Clock;
import java.time.ZoneId;
import java.util.stream.Stream;
import org.hibernate.annotations.TenantId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

class ArchitekturTest {

  private static final ArchRule DOMAIN_OHNE_FRAMEWORK =
      noClasses()
          .that()
          .resideInAPackage("..internal.domain..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "org.springframework..", "jakarta.persistence..", "jakarta.transaction..");

  private static final ArchRule HEXAGON =
      onionArchitecture()
          .domainModels("..internal.domain..")
          .applicationServices("..internal.application..")
          .adapter("adapter", "..internal.adapter..")
          .withOptionalLayers(true);

  private static final ArchRule API_NUR_WERTTYPEN =
      classes()
          .that()
          .resideInAPackage("..api..")
          .should()
          .beRecords()
          .orShould()
          .beInterfaces()
          .orShould()
          .beEnums();

  private static final ArchRule API_OHNE_INTERNA =
      noClasses()
          .that()
          .resideInAPackage("..api..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("..internal..");

  private static final ArchRule TESTKLASSEN_ENDEN_AUF_TEST_ODER_IT =
      classes()
          .that()
          .containAnyMethodsThat(
              annotatedWith(Test.class)
                  .or(annotatedWith(ParameterizedTest.class))
                  .or(annotatedWith("net.jqwik.api.Property"))
                  .or(annotatedWith("net.jqwik.api.Example")))
          .should()
          .haveSimpleNameEndingWith("Test")
          .orShould()
          .haveSimpleNameEndingWith("IT");

  private static final ArchRule KEINE_FELD_INJEKTION =
      GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;

  private static final ArchRule TRANSACTIONAL_METHODEN_NUR_IN_APPLICATION =
      methods()
          .that()
          .areMetaAnnotatedWith(Transactional.class)
          .or()
          .areMetaAnnotatedWith(jakarta.transaction.Transactional.class)
          .should()
          .beDeclaredInClassesThat()
          .resideInAPackage("..internal.application..");

  private static final ArchRule TRANSACTIONAL_KLASSEN_NUR_IN_APPLICATION =
      classes()
          .that()
          .areMetaAnnotatedWith(Transactional.class)
          .or()
          .areMetaAnnotatedWith(jakarta.transaction.Transactional.class)
          .should()
          .resideInAPackage("..internal.application..");

  private static final ArchRule DOMAIN_OHNE_SYSTEMUHR =
      noClasses()
          .that()
          .resideInAPackage("..internal.domain..")
          .should()
          .callMethodWhere(
              target(owner(resideInAPackage("java.time")))
                  .and(target(name("now")))
                  .and(not(target(rawParameterTypes(Clock.class)))))
          .orShould()
          .callMethod(Clock.class, "systemUTC")
          .orShould()
          .callMethod(Clock.class, "systemDefaultZone")
          .orShould()
          .callMethod(Clock.class, "system", ZoneId.class)
          .orShould()
          .callMethod(System.class, "currentTimeMillis")
          .orShould()
          .callMethod(System.class, "nanoTime");

  private static final JavaClasses MAKO =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("de.dmnsoftware.mako");

  private static final JavaClasses MAKO_TESTS =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.ONLY_INCLUDE_TESTS)
          .importPackages("de.dmnsoftware.mako");

  private static final JavaClasses FIXTURES =
      new ClassFileImporter().importPackages("archfixtures");

  static ArchRule modulStruktur(String basis) {
    return classes()
        .that()
        .resideInAPackage(basis + ".*..")
        .and()
        .resideOutsideOfPackage(basis + ".plattform..")
        .and()
        .doNotHaveSimpleName("package-info")
        .should()
        .resideInAnyPackage(
            basis + ".*.api..",
            basis + ".*.internal.domain..",
            basis + ".*.internal.application..",
            basis + ".*.internal.adapter..");
  }

  private static final ArchRule ENTITIES_NUR_IN_PERSISTENZ =
      classes()
          .that()
          .areAnnotatedWith(Entity.class)
          .should()
          .resideInAPackage("..internal.adapter.persistenz..");

  private static final ArchRule ENTITIES_MIT_MANDANT =
      classes()
          .that()
          .areAnnotatedWith(Entity.class)
          .should(
              new ArchCondition<>("genau ein Feld mit @TenantId haben") {
                @Override
                public void check(JavaClass klasse, ConditionEvents ereignisse) {
                  long felder =
                      klasse.getAllFields().stream()
                          .filter(feld -> feld.isAnnotatedWith(TenantId.class))
                          .count();
                  if (felder != 1) {
                    ereignisse.add(
                        SimpleConditionEvent.violated(
                            klasse, klasse.getName() + " hat " + felder + " Felder mit @TenantId"));
                  }
                }
              });

  static ArchRule jdbcInProzesseNurFuerAusnahmen(String basis) {
    return noClasses()
        .that()
        .resideInAPackage(basis + ".prozesse..")
        .and()
        .doNotHaveSimpleName("JdbcFristensuche")
        .and()
        .doNotHaveSimpleName("JdbcZuordnungsauskunft")
        .should()
        .dependOnClassesThat()
        .areAssignableTo(JdbcClient.class);
  }

  static ArchRule eventInternaNurInPlattform(String basis) {
    return noClasses()
        .that()
        .resideInAPackage(basis + "..")
        .and()
        .resideOutsideOfPackage(basis + ".plattform..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("org.springframework.modulith.events.core..");
  }

  static ArchRule unitTestsOhneSpring(String paket) {
    return noClasses()
        .that()
        .resideInAPackage(paket + "..")
        .and()
        .haveSimpleNameEndingWith("Test")
        .should()
        .beMetaAnnotatedWith("org.springframework.test.context.ContextConfiguration")
        .orShould()
        .beMetaAnnotatedWith("org.springframework.boot.test.context.SpringBootTest")
        .orShould()
        .beMetaAnnotatedWith("org.springframework.modulith.test.ApplicationModuleTest")
        .orShould()
        .beMetaAnnotatedWith("org.springframework.test.context.junit.jupiter.SpringJUnitConfig");
  }

  static Stream<ArchRule> regeln() {
    return Stream.of(
        modulStruktur("de.dmnsoftware.mako"),
        eventInternaNurInPlattform("de.dmnsoftware.mako"),
        jdbcInProzesseNurFuerAusnahmen("de.dmnsoftware.mako"),
        ENTITIES_NUR_IN_PERSISTENZ,
        ENTITIES_MIT_MANDANT,
        DOMAIN_OHNE_FRAMEWORK,
        HEXAGON,
        API_NUR_WERTTYPEN,
        API_OHNE_INTERNA,
        KEINE_FELD_INJEKTION,
        TRANSACTIONAL_METHODEN_NUR_IN_APPLICATION,
        TRANSACTIONAL_KLASSEN_NUR_IN_APPLICATION,
        DOMAIN_OHNE_SYSTEMUHR);
  }

  static Stream<Arguments> verstoesse() {
    return Stream.of(
        Arguments.of(DOMAIN_OHNE_FRAMEWORK, DomainMitJpa.class),
        Arguments.of(modulStruktur("archfixtures"), DomainImFalschenPaket.class),
        Arguments.of(HEXAGON, ApplicationMitAdapter.class),
        Arguments.of(HEXAGON, DomainMitAdapter.class),
        Arguments.of(API_NUR_WERTTYPEN, VeraenderlichesEreignis.class),
        Arguments.of(API_OHNE_INTERNA, EreignisMitInterna.class),
        Arguments.of(TESTKLASSEN_ENDEN_AUF_TEST_ODER_IT, RollenTests.class),
        Arguments.of(KEINE_FELD_INJEKTION, AdapterMitFeldInjektion.class),
        Arguments.of(TRANSACTIONAL_METHODEN_NUR_IN_APPLICATION, AdapterMitTransaktion.class),
        Arguments.of(TRANSACTIONAL_METHODEN_NUR_IN_APPLICATION, AdapterMitJakartaTransaktion.class),
        Arguments.of(TRANSACTIONAL_METHODEN_NUR_IN_APPLICATION, AdapterMitSchreibend.class),
        Arguments.of(TRANSACTIONAL_KLASSEN_NUR_IN_APPLICATION, TransaktionalerAdapter.class),
        Arguments.of(TRANSACTIONAL_KLASSEN_NUR_IN_APPLICATION, JakartaTransaktionalerAdapter.class),
        Arguments.of(DOMAIN_OHNE_SYSTEMUHR, DomainMitSystemuhr.class),
        Arguments.of(DOMAIN_OHNE_SYSTEMUHR, DomainMitZeitzone.class),
        Arguments.of(DOMAIN_OHNE_SYSTEMUHR, DomainMitSystemzeit.class),
        Arguments.of(unitTestsOhneSpring("archfixtures"), KontextImUnitTest.class),
        Arguments.of(eventInternaNurInPlattform("archfixtures"), AdapterMitEventInterna.class),
        Arguments.of(
            jdbcInProzesseNurFuerAusnahmen("archfixtures"), JdbcAusserhalbDerAusnahmen.class),
        Arguments.of(ENTITIES_NUR_IN_PERSISTENZ, DomainMitJpa.class),
        Arguments.of(ENTITIES_MIT_MANDANT, EntityOhneMandant.class));
  }

  @ParameterizedTest
  @MethodSource("regeln")
  void makoHaeltDieRegelEin(ArchRule regel) {
    regel.allowEmptyShould(true).check(MAKO);
  }

  @Test
  void importeSindNichtLeer() {
    assertThat(MAKO.contain(MakoApplication.class)).isTrue();
    assertThat(MAKO_TESTS.contain(ArchitekturTest.class)).isTrue();
  }

  @Test
  void testklassenEndenAufTestOderIT() {
    TESTKLASSEN_ENDEN_AUF_TEST_ODER_IT.check(MAKO_TESTS);
  }

  @Test
  void pruefungsTestsStartenKeinSpring() {
    unitTestsOhneSpring("de.dmnsoftware.mako.pruefung").check(MAKO_TESTS);
  }

  @Test
  void domainDarfDieUhrPerClockNutzen() {
    assertThatThrownBy(() -> DOMAIN_OHNE_SYSTEMUHR.check(FIXTURES))
        .message()
        .doesNotContain(DomainMitClock.class.getName());
  }

  @ParameterizedTest
  @MethodSource("verstoesse")
  void regelErkenntDenVerstoss(ArchRule regel, Class<?> verstoss) {
    assertThatThrownBy(() -> regel.check(FIXTURES))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining(verstoss.getName());
  }
}
