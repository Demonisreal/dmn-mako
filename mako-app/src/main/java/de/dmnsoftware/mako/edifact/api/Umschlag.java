package de.dmnsoftware.mako.edifact.api;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.nachricht.Contrl;

public record Umschlag(MarktpartnerId absender, Contrl.Partnerangabe empfaenger) {}
