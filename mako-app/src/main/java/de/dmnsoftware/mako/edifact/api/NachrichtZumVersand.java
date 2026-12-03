package de.dmnsoftware.mako.edifact.api;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.InterchangeSchreiber;
import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.nachricht.Nachricht;
import de.dmnsoftware.edifact.nachricht.Nachrichtenleser;
import de.dmnsoftware.edifact.nachricht.Nachrichtenschreiber;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public sealed interface NachrichtZumVersand
    permits ContrlZumVersand, AntwortdateiZumVersand, UtilmdZumVersand {

  UUID auftrag();

  String mandant();

  Umschlag umschlag();

  String edifact();

  default List<Nachrichtenrohling> rohlinge() {
    List<Nachrichtenrohling> rohlinge = new ArrayList<>();
    try (var leser =
        new InterchangeLeser(
            new ByteArrayInputStream(edifact().getBytes(StandardCharsets.ISO_8859_1)))) {
      new Nachrichtensammler(leser).forEachRemaining(rohlinge::add);
    }
    return rohlinge;
  }

  default List<Nachricht> nachrichten() {
    var leser = new Nachrichtenleser();
    return rohlinge().stream().map(leser::lesen).toList();
  }

  static String schreiben(
      Umschlag umschlag, List<? extends Nachricht> nachrichten, Instant erstellt) {
    var absender =
        Datenelement.of(umschlag.absender().id(), umschlag.absender().vergabestelle().unbCode());
    var unb =
        Interchangekopf.unb(
            absender,
            absender,
            erstellt.truncatedTo(ChronoUnit.MINUTES),
            "ENTWURF",
            Optional.empty(),
            false);
    var ausgabe = new ByteArrayOutputStream();
    try {
      var schreiber = new InterchangeSchreiber(ausgabe, Trennzeichen.STANDARD, unb);
      var nachrichtenschreiber = new Nachrichtenschreiber(Trennzeichen.STANDARD);
      for (var nachricht : nachrichten) {
        schreiber.nachricht(nachricht.kopf(), nachrichtenschreiber.schreiben(nachricht));
      }
      schreiber.abschliessen();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return ausgabe.toString(StandardCharsets.ISO_8859_1);
  }
}
