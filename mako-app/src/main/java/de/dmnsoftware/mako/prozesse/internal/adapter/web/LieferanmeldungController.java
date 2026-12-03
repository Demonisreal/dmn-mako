package de.dmnsoftware.mako.prozesse.internal.adapter.web;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.mako.prozesse.internal.application.Anmeldestand;
import de.dmnsoftware.mako.prozesse.internal.application.Lieferanmeldungen;
import de.dmnsoftware.mako.prozesse.internal.application.Marktpartnerkennungen;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.servers.Server;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/vertrieb/lieferanmeldungen")
@OpenAPIDefinition(
    info = @Info(title = "mako Vertrieb", version = "1"),
    servers = @Server(url = "/"))
@SecurityScheme(
    name = "token",
    type = SecuritySchemeType.HTTP,
    scheme = "bearer",
    bearerFormat = "JWT")
@Tag(name = "Lieferanmeldungen")
@SecurityRequirement(name = "token")
@ApiResponse(
    responseCode = "400",
    description = "Anfrage ist formal ungültig",
    content =
        @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
            schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(
    responseCode = "401",
    description = "Kein oder kein gültiges Token",
    content = @Content)
@ApiResponse(responseCode = "403", description = "Rolle oder Mandant fehlt", content = @Content)
class LieferanmeldungController {

  private static final JsonMapper KANONISCH =
      JsonMapper.builder().enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY).build();
  private static final Pattern NICHT_UNOC = Pattern.compile("[^\\x20-\\x7E\\xA0-\\xFF]");

  private final Lieferanmeldungen lieferanmeldungen;

  LieferanmeldungController(Lieferanmeldungen lieferanmeldungen) {
    this.lieferanmeldungen = lieferanmeldungen;
  }

  @PostMapping(produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("hasRole('vertrieb')")
  @Operation(summary = "Lieferbeginn für eine Marktlokation beim Netzbetreiber anmelden")
  @ApiResponse(
      responseCode = "202",
      description = "Anmeldung angenommen",
      headers = @Header(name = HttpHeaders.LOCATION, description = "Adresse des Stands"))
  @ApiResponse(
      responseCode = "409",
      description = "Für Marktlokation und Beginn läuft schon eine Anmeldung",
      content =
          @Content(
              mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description =
          "Prüfziffer falsch, Vorlauffrist unterschritten oder Idempotency-Key mit anderem Inhalt",
      content =
          @Content(
              mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "503",
      description = "Werktagskalender für das laufende Jahr fehlt",
      content =
          @Content(
              mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
              schema = @Schema(implementation = ProblemDetail.class)))
  ResponseEntity<Anmeldestand> anmelden(
      @Parameter(
              in = ParameterIn.HEADER,
              required = true,
              description =
                  "UUID je fachlicher Anmeldung. Eine Wiederholung mit gleichem Schlüssel und"
                      + " gleichem Inhalt liefert dieselbe Anmeldung, 24 Stunden lang.")
          @RequestHeader("Idempotency-Key")
          UUID schluessel,
      @Valid @RequestBody Lieferanmeldung anfrage) {
    kennungenPruefen(anfrage);
    zeichensatzPruefen(anfrage);
    UUID vorgang;
    try {
      vorgang =
          lieferanmeldungen.annehmen(
              schluessel.toString(), fingerabdruck(anfrage), anfrage.anmeldung());
    } catch (DataIntegrityViolationException gleichzeitig) {
      vorgang =
          lieferanmeldungen.annehmen(
              schluessel.toString(), fingerabdruck(anfrage), anfrage.anmeldung());
    }
    return ResponseEntity.accepted()
        .location(
            ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(vorgang)
                .toUri())
        .body(lieferanmeldungen.stand(vorgang).orElseThrow());
  }

  @GetMapping(path = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize("hasAnyRole('vertrieb', 'sachbearbeitung', 'teamleitung')")
  @Operation(summary = "Stand einer Lieferanmeldung abfragen")
  @ApiResponse(responseCode = "200", description = "Aktueller Stand")
  @ApiResponse(
      responseCode = "404",
      description = "Keine Anmeldung mit dieser ID für den Mandanten",
      content =
          @Content(
              mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
              schema = @Schema(implementation = ProblemDetail.class)))
  Anmeldestand stand(@PathVariable UUID id) {
    return lieferanmeldungen.stand(id).orElseThrow(() -> new Vertriebsprobleme.Unbekannt(id));
  }

  private static void kennungenPruefen(Lieferanmeldung anfrage) {
    try {
      new MaloId(anfrage.malo());
    } catch (IllegalArgumentException e) {
      throw new Vertriebsprobleme.Pruefziffer("malo");
    }
    try {
      Marktpartnerkennungen.aus(anfrage.netzbetreiber());
    } catch (IllegalArgumentException e) {
      throw new Vertriebsprobleme.Pruefziffer("netzbetreiber");
    }
  }

  private static void zeichensatzPruefen(Lieferanmeldung anfrage) {
    var kunde = anfrage.kunde();
    var anschrift = anfrage.korrespondenzanschrift();
    unoc("kundennummer", anfrage.kundennummer());
    unoc("bilanzkreis", anfrage.bilanzkreis());
    unoc("kunde.nachname", kunde.nachname());
    unoc("kunde.vorname", kunde.vorname());
    unoc("kunde.firmenname", kunde.firmenname());
    unoc("korrespondenzanschrift.strasse", anschrift.strasse());
    unoc("korrespondenzanschrift.hausnummer", anschrift.hausnummer());
    unoc("korrespondenzanschrift.postleitzahl", anschrift.postleitzahl());
    unoc("korrespondenzanschrift.ort", anschrift.ort());
  }

  private static void unoc(String feld, String text) {
    if (text == null) {
      return;
    }
    var fremd = NICHT_UNOC.matcher(text);
    if (fremd.find()) {
      throw new Vertriebsprobleme.Zeichensatz(feld, text.codePointAt(fremd.start()));
    }
  }

  private static String fingerabdruck(Lieferanmeldung anfrage) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(KANONISCH.writeValueAsString(anfrage).getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
