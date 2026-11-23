package archfixtures.beispiel.internal.adapter;

import java.time.Clock;
import org.springframework.beans.factory.annotation.Autowired;

public class AdapterMitFeldInjektion {

  @Autowired private Clock uhr;
}
