package de.dmnsoftware.edifact.testdaten;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.SegmentLeser;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public final class Segmentbau {

  private static final DateTimeFormatter DTM_303 =
      DateTimeFormatter.ofPattern("uuuuMMddHHmm").withZone(ZoneOffset.UTC);
  private static final DateTimeFormatter DTM_102 = DateTimeFormatter.ofPattern("uuuuMMdd");

  private final List<Segment> segmente = new ArrayList<>();

  public Segmentbau segment(String text) {
    try (var leser =
        new SegmentLeser(new ByteArrayInputStream((text + "'").getBytes(ISO_8859_1)))) {
      segmente.add(leser.next().segment());
      if (leser.hasNext()) {
        throw new IllegalArgumentException("Genau ein Segment ohne Segmentende erwartet");
      }
    }
    return this;
  }

  public Segmentbau segment(String tag, Datenelement... elemente) {
    segmente.add(new Segment(tag, elemente).gekuerzt());
    return this;
  }

  public Segmentbau dtm(String qualifier, Instant zeitpunkt) {
    return segment("DTM", Datenelement.of(qualifier, DTM_303.format(zeitpunkt) + "+00", "303"));
  }

  public Segmentbau dtm(String qualifier, LocalDate datum) {
    return segment("DTM", Datenelement.of(qualifier, DTM_102.format(datum), "102"));
  }

  public Segmentbau nad(String qualifier, MarktpartnerId partner) {
    return segment(
        "NAD",
        Datenelement.of(qualifier),
        Datenelement.of(partner.id(), "", partner.vergabestelle().nadCode()));
  }

  public List<Segment> segmente() {
    return List.copyOf(segmente);
  }
}
