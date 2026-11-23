package de.dmnsoftware.mako.edifact.internal.domain;

import de.dmnsoftware.edifact.interchange.InterchangeSchreiber;
import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.nachricht.Nachricht;
import de.dmnsoftware.edifact.nachricht.Nachrichtenschreiber;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import de.dmnsoftware.mako.edifact.api.AntwortdateiZumVersand;
import de.dmnsoftware.mako.edifact.api.ContrlZumVersand;
import de.dmnsoftware.mako.edifact.api.NachrichtZumVersand;
import de.dmnsoftware.mako.edifact.api.UtilmdZumVersand;
import de.dmnsoftware.mako.transport.api.DateiZumVersand;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

public final class Ausgangsdatei {

  private static final DateTimeFormatter TAG =
      DateTimeFormatter.ofPattern("uuuuMMdd").withZone(ZoneOffset.UTC);
  private static final int KENNUNG_LAENGE = 35;

  private Ausgangsdatei() {}

  public static MarktpartnerId absender(
      MarktpartnerId vorschlag, List<MarktpartnerId> eigeneMarktpartner) {
    if (eigeneMarktpartner.isEmpty()) {
      throw new IllegalStateException("Mandant hat keine eigene MP-ID für den Versand");
    }
    return eigeneMarktpartner.stream()
        .filter(eigene -> eigene.id().equals(vorschlag.id()))
        .findFirst()
        .orElse(eigeneMarktpartner.getFirst());
  }

  public static DateiZumVersand fuer(
      NachrichtZumVersand auftrag, MarktpartnerId absender, String referenz, Instant erstellt) {
    var empfaenger = auftrag.umschlag().empfaenger();
    List<Nachricht> nachrichten =
        switch (auftrag) {
          case ContrlZumVersand contrl -> List.of(contrl.contrl());
          case AntwortdateiZumVersand antwort -> List.copyOf(antwort.aperaks());
          case UtilmdZumVersand utilmd -> List.of(utilmd.utilmd());
        };
    var unb =
        Interchangekopf.unb(
            Datenelement.of(absender.id(), absender.vergabestelle().unbCode()),
            Datenelement.of(empfaenger.id(), empfaenger.qualifier()),
            erstellt,
            referenz,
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
    var typ = nachrichten.getFirst().kopf().kennung().typ();
    var dateiname =
        String.join(
                "_",
                typ,
                "",
                kennung(absender.id()),
                kennung(empfaenger.id()),
                TAG.format(erstellt),
                referenz)
            + ".txt";
    return new DateiZumVersand(
        auftrag.auftrag(), auftrag.mandant(), empfaenger.id(), dateiname, ausgabe.toByteArray());
  }

  private static String kennung(String id) {
    var sicher = id.replaceAll("[^0-9A-Za-z]", "-");
    return sicher.substring(0, Math.min(sicher.length(), KENNUNG_LAENGE));
  }
}
