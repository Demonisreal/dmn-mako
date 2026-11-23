package archfixtures.beispiel.internal.domain;

import archfixtures.beispiel.internal.adapter.TransaktionalerAdapter;

public class DomainMitAdapter {

  private final TransaktionalerAdapter adapter;

  DomainMitAdapter(TransaktionalerAdapter adapter) {
    this.adapter = adapter;
  }
}
