package de.dmnsoftware.mako.prozesse.internal.adapter.web;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.mako.prozesse.internal.application.Anmeldung;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Kundenart;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Wechselgrund;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

record Lieferanmeldung(
    @NotNull @Pattern(regexp = "[0-9]{11}") String malo,
    @NotNull @Pattern(regexp = "[0-9]{13}") String netzbetreiber,
    @NotNull LocalDate zuordnungsbeginn,
    @NotNull Wechselgrund grund,
    @NotNull Kundenart kundenart,
    @NotBlank @Size(max = 35) String kundennummer,
    @NotNull @Valid Kunde kunde,
    @NotNull @Valid Korrespondenzanschrift korrespondenzanschrift,
    LocalDate vertragsbindungBis,
    @NotBlank @Size(max = 35) String bilanzkreis) {

  record Kunde(
      @Size(max = 70) String nachname,
      @Size(max = 70) String vorname,
      @Size(max = 70) String firmenname) {

    @JsonIgnore
    @Schema(hidden = true)
    @AssertTrue(message = "Kunde ist entweder Person mit Nachname oder Firma")
    boolean isPersonOderFirma() {
      return gesetzt(firmenname) ? !gesetzt(nachname) && !gesetzt(vorname) : gesetzt(nachname);
    }

    Utilmd.Name name() {
      if (gesetzt(firmenname)) {
        return new Utilmd.Name(List.of(firmenname), "Z02");
      }
      return new Utilmd.Name(
          gesetzt(vorname) ? List.of(nachname, vorname) : List.of(nachname), "Z01");
    }

    private static boolean gesetzt(String teil) {
      return teil != null && !teil.isBlank();
    }
  }

  record Korrespondenzanschrift(
      @NotBlank @Size(max = 35) String strasse,
      @Size(max = 35) String hausnummer,
      @NotBlank @Size(max = 17) String postleitzahl,
      @NotBlank @Size(max = 35) String ort,
      @NotNull @Pattern(regexp = "[A-Z]{2}") String land) {}

  Anmeldung anmeldung() {
    return new Anmeldung(
        malo,
        netzbetreiber,
        zuordnungsbeginn,
        grund,
        kundenart,
        kundennummer,
        kunde.name(),
        new Utilmd.Anschrift(
            List.of(
                korrespondenzanschrift.strasse(),
                "",
                Optional.ofNullable(korrespondenzanschrift.hausnummer()).orElse("")),
            korrespondenzanschrift.ort(),
            Optional.of(korrespondenzanschrift.postleitzahl()),
            korrespondenzanschrift.land()),
        Optional.ofNullable(vertragsbindungBis),
        bilanzkreis);
  }
}
