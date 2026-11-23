package archfixtures.beispiel.internal.adapter;

import org.springframework.transaction.annotation.Transactional;

public class AdapterMitTransaktion {

  @Transactional
  public void speichern() {}
}
