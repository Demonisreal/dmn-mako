package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Ebene;

public enum Strukturfehler {
  SEGMENT_NICHT_ERLAUBT(Ebene.UCS, 15),
  SEGMENT_ZU_OFT(Ebene.UCS, 35),
  GRUPPE_ZU_OFT(Ebene.UCS, 36),
  SEGMENT_FEHLT(Ebene.UCS, 13),
  ELEMENT_FEHLT(Ebene.UCD, 13),
  WERT_NICHT_ERLAUBT(Ebene.UCD, 12),
  ZEICHENART_FALSCH(Ebene.UCD, 37),
  ZU_LANG(Ebene.UCD, 39),
  ZU_KURZ(Ebene.UCD, 40);

  private final Ebene ebene;
  private final int code;

  Strukturfehler(Ebene ebene, int code) {
    this.ebene = ebene;
    this.code = code;
  }

  public Ebene ebene() {
    return ebene;
  }

  public int code() {
    return code;
  }
}
