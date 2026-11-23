package de.dmnsoftware.mako.edifact.api;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import java.util.Optional;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "art")
@JsonSubTypes({
  @JsonSubTypes.Type(value = GelesenerGeschaeftsvorfall.Vorgang.class, name = "vorgang"),
  @JsonSubTypes.Type(value = GelesenerGeschaeftsvorfall.GanzeNachricht.class, name = "nachricht")
})
public sealed interface GelesenerGeschaeftsvorfall {

  int position();

  Optional<String> pruefidentifikator();

  record Vorgang(int position, String vorgangsnummer, Optional<String> pruefidentifikator)
      implements GelesenerGeschaeftsvorfall {}

  record GanzeNachricht(int position, Optional<String> pruefidentifikator)
      implements GelesenerGeschaeftsvorfall {}
}
