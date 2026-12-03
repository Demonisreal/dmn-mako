package de.dmnsoftware.mako;

import java.time.Duration;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.junit.jupiter.SpringExtension;

final class TabellenLeeren implements BeforeEachCallback {

  @Override
  public void beforeEach(ExtensionContext context) {
    leeren(SpringExtension.getApplicationContext(context));
  }

  static void leeren(ApplicationContext kontext) {
    kontext.getBean(Laufende.class).abwarten(Duration.ofSeconds(10));
    TestUmgebung.leeren();
  }
}
