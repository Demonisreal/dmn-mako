package de.dmnsoftware.edifact.interchange;

import de.dmnsoftware.edifact.syntax.GelesenesSegment;

public sealed interface Ereignis {

  record NachrichtBeginn(Nachrichtenkopf kopf, GelesenesSegment unh) implements Ereignis {}

  record Nutzsegment(GelesenesSegment segment, int position) implements Ereignis {}

  record NachrichtEnde(GelesenesSegment unt) implements Ereignis {}

  record InterchangeEnde(GelesenesSegment unz) implements Ereignis {}
}
