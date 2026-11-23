package de.dmnsoftware.mako.transport.internal.application;

import de.dmnsoftware.mako.transport.api.DateiZumVersand;
import java.time.Instant;
import java.util.UUID;

public interface Ausgaenge {

  boolean anlegen(DateiZumVersand datei, Instant erzeugtUm);

  boolean bereit(UUID auftrag);

  boolean alsVersendet(UUID auftrag, Instant versendetUm);
}
