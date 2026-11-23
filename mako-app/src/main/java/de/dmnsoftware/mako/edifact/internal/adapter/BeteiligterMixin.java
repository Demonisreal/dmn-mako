package de.dmnsoftware.mako.edifact.internal.adapter;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import org.springframework.boot.jackson.JacksonMixin;

@JacksonMixin(Utilmd.Beteiligter.class)
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "art")
@JsonSubTypes({
  @JsonSubTypes.Type(value = Utilmd.Beteiligter.Marktpartner.class, name = "marktpartner"),
  @JsonSubTypes.Type(value = Utilmd.Beteiligter.Kunde.class, name = "kunde")
})
interface BeteiligterMixin {}
