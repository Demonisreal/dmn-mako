package de.dmnsoftware.mako.transport.api;

import java.io.InputStream;
import java.util.UUID;

public interface Eingangsdateien {

  InputStream oeffnen(String mandant, UUID eingang);
}
