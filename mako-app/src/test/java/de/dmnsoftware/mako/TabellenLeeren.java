package de.dmnsoftware.mako;

import javax.sql.DataSource;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.test.context.junit.jupiter.SpringExtension;

final class TabellenLeeren implements BeforeEachCallback {

  @Override
  public void beforeEach(ExtensionContext context) {
    TestUmgebung.leeren(SpringExtension.getApplicationContext(context).getBean(DataSource.class));
  }
}
