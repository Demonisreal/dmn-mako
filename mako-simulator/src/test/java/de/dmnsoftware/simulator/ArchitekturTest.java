package de.dmnsoftware.simulator;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.name;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.core.domain.properties.HasParameterTypes.Predicates.rawParameterTypes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import archfixtures.app.AppMitSpring;
import archfixtures.her.Her;
import archfixtures.kern.KernMitClock;
import archfixtures.kern.KernMitSpring;
import archfixtures.kern.KernMitSystemuhr;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import de.dmnsoftware.simulator.app.SimulatorApplication;
import de.dmnsoftware.simulator.netzbetreiber.Netzbetreiber;
import java.time.Clock;
import java.time.ZoneId;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ArchitekturTest {

  private static final ArchRule KERN_OHNE_SPRING =
      noClasses()
          .that()
          .resideOutsideOfPackage("..app..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.springframework..");

  private static final ArchRule KERN_OHNE_SYSTEMUHR =
      noClasses()
          .that()
          .resideOutsideOfPackage("..app..")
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

  private static final JavaClasses SIMULATOR =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("de.dmnsoftware.simulator");

  private static final JavaClasses FIXTURES =
      new ClassFileImporter().importPackages("archfixtures");

  static ArchRule zyklenfrei(String basis) {
    return slices().matching(basis + ".(*)..").should().beFreeOfCycles();
  }

  static Stream<ArchRule> regeln() {
    return Stream.of(KERN_OHNE_SPRING, KERN_OHNE_SYSTEMUHR, zyklenfrei("de.dmnsoftware.simulator"));
  }

  static Stream<Arguments> verstoesse() {
    return Stream.of(
        Arguments.of(KERN_OHNE_SPRING, KernMitSpring.class),
        Arguments.of(KERN_OHNE_SYSTEMUHR, KernMitSystemuhr.class),
        Arguments.of(zyklenfrei("archfixtures"), Her.class));
  }

  @ParameterizedTest
  @MethodSource("regeln")
  void simulatorHaeltDieRegelEin(ArchRule regel) {
    regel.check(SIMULATOR);
  }

  @Test
  void importIstNichtLeer() {
    assertThat(SIMULATOR.contain(SimulatorApplication.class)).isTrue();
    assertThat(SIMULATOR.contain(Netzbetreiber.class)).isTrue();
  }

  @ParameterizedTest
  @MethodSource("verstoesse")
  void regelErkenntDenVerstoss(ArchRule regel, Class<?> verstoss) {
    assertThatThrownBy(() -> regel.check(FIXTURES))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining(verstoss.getName());
  }

  @Test
  void appDarfSpringUndSystemuhrNutzen() {
    assertThatThrownBy(() -> KERN_OHNE_SPRING.check(FIXTURES))
        .message()
        .doesNotContain(AppMitSpring.class.getName());
    assertThatThrownBy(() -> KERN_OHNE_SYSTEMUHR.check(FIXTURES))
        .message()
        .doesNotContain(AppMitSpring.class.getName())
        .doesNotContain(KernMitClock.class.getName());
  }
}
