package de.dmnsoftware.edifact.nachricht;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Segment;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

final class Segmentbau {

  private static final DateTimeFormatter DTM_303 =
      DateTimeFormatter.ofPattern("uuuuMMddHHmm").withZone(ZoneOffset.UTC);
  private static final DateTimeFormatter DTM_102 = DateTimeFormatter.ofPattern("uuuuMMdd");

  private final List<Segment> segmente = new ArrayList<>();

  Segmentbau segment(String tag, Datenelement... elemente) {
    segmente.add(new Segment(tag, elemente).gekuerzt());
    return this;
  }

  Segmentbau dtm(String qualifier, Instant zeitpunkt) {
    var text = DTM_303.format(zeitpunkt);
    if (text.length() != 12 || !zeitpunkt.truncatedTo(ChronoUnit.MINUTES).equals(zeitpunkt)) {
      throw new IllegalArgumentException("Zeitpunkt passt nicht in DTM 303");
    }
    return segment("DTM", Datenelement.of(qualifier, text + "+00", "303"));
  }

  Segmentbau dtm(String qualifier, LocalDate datum) {
    var text = DTM_102.format(datum);
    if (text.length() != 8) {
      throw new IllegalArgumentException("Datum passt nicht in DTM 102");
    }
    return segment("DTM", Datenelement.of(qualifier, text, "102"));
  }

  Segmentbau nad(String qualifier, MarktpartnerId partner) {
    return segment(
        "NAD",
        Datenelement.of(qualifier),
        Datenelement.of(partner.id(), "", partner.vergabestelle().nadCode()));
  }

  Segmentbau rff(String qualifier, String referenz) {
    return segment("RFF", Datenelement.of(qualifier, referenz));
  }

  List<Segment> segmente() {
    return List.copyOf(segmente);
  }
}
