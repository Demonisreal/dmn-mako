package de.dmnsoftware.mako.prozesse.internal.adapter.web;

import de.dmnsoftware.mako.prozesse.internal.application.Lieferanmeldungen;
import de.dmnsoftware.mako.prozesse.internal.application.LieferbeginnAnlegen;
import java.net.URI;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice(assignableTypes = LieferanmeldungController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class Vertriebsprobleme extends ResponseEntityExceptionHandler {

  static final class Unbekannt extends RuntimeException {

    Unbekannt(UUID id) {
      super("Keine Lieferanmeldung " + id);
    }
  }

  static final class Pruefziffer extends RuntimeException {

    private final String feld;

    Pruefziffer(String feld) {
      super("Prüfziffer falsch in " + feld);
      this.feld = feld;
    }
  }

  static final class Zeichensatz extends RuntimeException {

    private final String feld;
    private final int zeichen;

    Zeichensatz(String feld, int zeichen) {
      super("Zeichen außerhalb von UNOC in " + feld);
      this.feld = feld;
      this.zeichen = zeichen;
    }
  }

  @ExceptionHandler
  ProblemDetail zeichensatz(Zeichensatz fehler) {
    var problem =
        problem(
            HttpStatus.BAD_REQUEST,
            "zeichensatz",
            "Zeichen lässt sich in EDIFACT (UNOC, ISO 8859-1) nicht übertragen");
    problem.setProperty("feld", fehler.feld);
    problem.setProperty("zeichen", "U+%04X".formatted(fehler.zeichen));
    return problem;
  }

  @ExceptionHandler
  ProblemDetail unbekannt(Unbekannt fehler) {
    return problem(HttpStatus.NOT_FOUND, "nicht-gefunden", "Keine Lieferanmeldung mit dieser ID");
  }

  @ExceptionHandler
  ProblemDetail pruefziffer(Pruefziffer fehler) {
    var problem =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT, "pruefziffer", "Kennung hat eine falsche Prüfziffer");
    problem.setProperty("feld", fehler.feld);
    return problem;
  }

  @ExceptionHandler
  ProblemDetail zuFrueh(Lieferanmeldungen.ZuFrueh fehler) {
    var problem =
        problem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "vorlauffrist",
            "Zuordnungsbeginn liegt vor dem frühesten möglichen Beginn");
    problem.setProperty("fruehesterBeginn", fehler.fruehesterBeginn().toString());
    return problem;
  }

  @ExceptionHandler
  ProblemDetail andererInhalt(Lieferanmeldungen.AndererInhalt fehler) {
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "idempotency-key",
        "Idempotency-Key wurde mit anderem Inhalt schon verwendet");
  }

  @ExceptionHandler
  ProblemDetail offen(LieferbeginnAnlegen.OffeneAnmeldung fehler) {
    return problem(
        HttpStatus.CONFLICT,
        "offene-anmeldung",
        "Für Marktlokation und Beginn läuft schon eine Anmeldung");
  }

  @ExceptionHandler
  ProblemDetail gleichzeitig(DataIntegrityViolationException fehler) {
    for (Throwable ursache = fehler; ursache != null; ursache = ursache.getCause()) {
      if (ursache instanceof ConstraintViolationException verletzung
          && "ein_offener_lieferbeginn".equals(verletzung.getConstraintName())) {
        return problem(
            HttpStatus.CONFLICT,
            "offene-anmeldung",
            "Für Marktlokation und Beginn läuft schon eine Anmeldung");
      }
    }
    throw fehler;
  }

  @ExceptionHandler
  ProblemDetail kalenderluecke(Lieferanmeldungen.Kalenderluecke fehler) {
    return problem(
        HttpStatus.SERVICE_UNAVAILABLE,
        "kalenderluecke",
        "Werktagskalender für das laufende Jahr fehlt");
  }

  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception fehler,
      Object inhalt,
      HttpHeaders kopf,
      HttpStatusCode status,
      WebRequest anfrage) {
    var antwort = super.handleExceptionInternal(fehler, inhalt, kopf, status, anfrage);
    if (antwort != null
        && antwort.getBody() instanceof ProblemDetail problem
        && status.value() == HttpStatus.BAD_REQUEST.value()) {
      problem.setType(URI.create("/probleme/eingabe"));
    }
    return antwort;
  }

  private static ProblemDetail problem(HttpStatus status, String typ, String detail) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setType(URI.create("/probleme/" + typ));
    return problem;
  }
}
