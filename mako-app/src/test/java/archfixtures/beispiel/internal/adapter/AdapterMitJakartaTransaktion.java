package archfixtures.beispiel.internal.adapter;

import jakarta.transaction.Transactional;

public class AdapterMitJakartaTransaktion {

  @Transactional
  public void speichern() {}
}
