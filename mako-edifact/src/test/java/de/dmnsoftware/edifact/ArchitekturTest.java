package de.dmnsoftware.edifact;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.name;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.core.domain.properties.HasParameterTypes.Predicates.rawParameterTypes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import de.dmnsoftware.edifact.syntax.LeseGrenzen;
import de.dmnsoftware.edifact.syntax.SegmentLeser;
import de.dmnsoftware.edifact.syntax.SegmentSchreiber;
import java.io.File;
import java.time.Clock;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class ArchitekturTest {

  private static final JavaClasses EDIFACT =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("de.dmnsoftware.edifact");

  @Test
  void schichtenSyntaxInterchangeNachricht() {
    layeredArchitecture()
        .consideringOnlyDependenciesInLayers()
        .layer("syntax")
        .definedBy("..edifact.syntax..")
        .layer("kennung")
        .definedBy("..edifact.kennung..")
        .layer("interchange")
        .definedBy("..edifact.interchange..")
        .layer("nachricht")
        .definedBy("..edifact.nachricht..")
        .whereLayer("nachricht")
        .mayNotBeAccessedByAnyLayer()
        .whereLayer("interchange")
        .mayOnlyBeAccessedByLayers("nachricht")
        .whereLayer("syntax")
        .mayOnlyBeAccessedByLayers("interchange", "nachricht")
        .whereLayer("kennung")
        .mayOnlyBeAccessedByLayers("interchange", "nachricht")
        .check(EDIFACT);
  }

  @Test
  void kennungenHaengenVonNichtsAb() {
    noClasses()
        .that()
        .resideInAPackage("..edifact.kennung..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            "..edifact.syntax..", "..edifact.interchange..", "..edifact.nachricht..")
        .check(EDIFACT);
  }

  @Test
  void nachrichtenLesenUndSchreibenNichtSelbst() {
    noClasses()
        .that()
        .resideInAPackage("..edifact.nachricht..")
        .should()
        .dependOnClassesThat()
        .belongToAnyOf(SegmentLeser.class, SegmentSchreiber.class, LeseGrenzen.class)
        .check(EDIFACT);
  }

  @Test
  void keineZyklen() {
    slices().matching("de.dmnsoftware.edifact.(*)..").should().beFreeOfCycles().check(EDIFACT);
  }

  @Test
  void nurDasJdk() {
    classes()
        .should()
        .onlyDependOnClassesThat()
        .resideInAnyPackage("java..", "de.dmnsoftware.edifact..")
        .check(EDIFACT);
  }

  @Test
  void keinDateisystem() {
    noClasses()
        .should()
        .dependOnClassesThat()
        .belongToAnyOf(File.class)
        .orShould()
        .dependOnClassesThat()
        .resideInAPackage("java.nio.file..")
        .check(EDIFACT);
  }

  @Test
  void keineSystemuhr() {
    noClasses()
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
        .callMethod(System.class, "nanoTime")
        .check(EDIFACT);
  }
}
