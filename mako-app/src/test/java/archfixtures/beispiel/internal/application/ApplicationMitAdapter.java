package archfixtures.beispiel.internal.application;

import archfixtures.beispiel.internal.adapter.TransaktionalerAdapter;

public class ApplicationMitAdapter {

  private final TransaktionalerAdapter adapter;

  ApplicationMitAdapter(TransaktionalerAdapter adapter) {
    this.adapter = adapter;
  }
}
