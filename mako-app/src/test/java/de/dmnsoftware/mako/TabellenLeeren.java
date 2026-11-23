package de.dmnsoftware.mako;

import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

final class TabellenLeeren implements BeforeEachCallback {

  @Override
  public void beforeEach(ExtensionContext context) {
    TestUmgebung.leeren();
  }
}
