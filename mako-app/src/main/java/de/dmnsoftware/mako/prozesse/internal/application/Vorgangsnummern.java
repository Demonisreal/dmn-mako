package de.dmnsoftware.mako.prozesse.internal.application;

import java.util.Locale;
import java.util.UUID;

final class Vorgangsnummern {

  private Vorgangsnummern() {}

  static String neu(UUID vorgang) {
    return "V" + vorgang.toString().replace("-", "").substring(0, 20).toUpperCase(Locale.ROOT);
  }
}
