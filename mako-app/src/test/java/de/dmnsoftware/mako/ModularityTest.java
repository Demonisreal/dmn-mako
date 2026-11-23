package de.dmnsoftware.mako;

import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

class ModularityTest {

  private static final ApplicationModules MODULE = ApplicationModules.of(MakoApplication.class);

  @Test
  void modulgrenzenWerdenEingehalten() {
    MODULE.verify();
  }

  @Test
  void moduleSindVollstaendig() {
    assertThat(MODULE.stream().map(ApplicationModule::getIdentifier).map(Object::toString))
        .containsExactlyInAnyOrder(
            "transport", "edifact", "pruefung", "prozesse", "messwerte", "klaerfall", "plattform");
  }

  @Test
  void erlaubteAbhaengigkeitenEntsprechenAdr0002() {
    var plattform = "plattform :: <<UNNAMED>>";
    var erwartet =
        Map.of(
            "transport", Set.of(plattform),
            "edifact", Set.of(plattform, "transport :: api"),
            "pruefung", Set.of(plattform, "edifact :: api"),
            "prozesse",
                Set.of(plattform, "plattform :: mandant", "pruefung :: api", "edifact :: api"),
            "messwerte", Set.of(plattform, "pruefung :: api", "edifact :: api"),
            "klaerfall",
                Set.of(
                    plattform,
                    "transport :: api",
                    "edifact :: api",
                    "pruefung :: api",
                    "prozesse :: api",
                    "messwerte :: api"),
            "plattform", Set.<String>of());

    var aufgeloest =
        MODULE.stream()
            .collect(
                toMap(
                    modul -> modul.getIdentifier().toString(),
                    modul ->
                        modul.getAllowedDependencies(MODULE).stream()
                            .map(erlaubt ->
                                erlaubt.getTargetModule().getIdentifier()
                                    + " :: "
                                    + erlaubt.getTargetNamedInterface().getName())
                            .collect(toSet())));

    assertThat(aufgeloest).isEqualTo(erwartet);
  }

  @Test
  void dokumentationWirdGeschrieben(@TempDir Path ausgabe) {
    new Documenter(MODULE, Documenter.Options.defaults().withOutputFolder(ausgabe.toString()))
        .writeDocumentation();

    assertThat(ausgabe)
        .isDirectoryContaining("glob:**/components.puml")
        .isDirectoryContaining("glob:**/module-prozesse.puml")
        .isDirectoryContaining("glob:**/all-docs.adoc");
  }
}
