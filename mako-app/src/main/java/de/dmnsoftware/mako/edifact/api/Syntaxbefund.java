package de.dmnsoftware.mako.edifact.api;

import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import java.util.Optional;

public record Syntaxbefund(
    EdifactSyntaxFehler.Grund grund,
    EdifactSyntaxFehler.Ebene ebene,
    long segmentnummer,
    String segment,
    int elementposition,
    int komponentenposition,
    Optional<Nachrichtenbezug> nachricht) {

  public record Nachrichtenbezug(String referenz, Datenelement kennung, int segmentposition) {}
}
