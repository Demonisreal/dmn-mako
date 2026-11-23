package de.dmnsoftware.mako.pruefung.internal.domain.regel;

public enum Wirkung {
  VORAUSSETZUNG,
  ANFORDERUNG,
  BEDINGTE_ANFORDERUNG,
  HINWEIS;

  public static Wirkung nachNummernkreis(BedingungsId id) {
    int nummer = id.nummer();
    if (nummer < 500) {
      return VORAUSSETZUNG;
    }
    return nummer < 900 ? HINWEIS : ANFORDERUNG;
  }
}
