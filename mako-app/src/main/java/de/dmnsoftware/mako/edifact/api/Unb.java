package de.dmnsoftware.mako.edifact.api;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.edifact.syntax.Segment;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "art")
@JsonSubTypes({
  @JsonSubTypes.Type(value = Unb.Gelesen.class, name = "gelesen"),
  @JsonSubTypes.Type(value = Unb.Roh.class, name = "roh"),
  @JsonSubTypes.Type(value = Unb.Unbrauchbar.class, name = "unbrauchbar")
})
public sealed interface Unb {

  record Gelesen(Interchangekopf kopf, Segment segment) implements Unb {}

  record Roh(Segment segment) implements Unb {}

  record Unbrauchbar(String grund) implements Unb {}
}
