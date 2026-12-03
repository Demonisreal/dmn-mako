package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;

public final class Marktpartnerkennungen {

  private Marktpartnerkennungen() {}

  public static MarktpartnerId aus(String id) {
    if (id.startsWith("99")) {
      return new MarktpartnerId(id, Vergabestelle.BDEW);
    }
    return new MarktpartnerId(id, id.startsWith("98") ? Vergabestelle.DVGW : Vergabestelle.GS1);
  }
}
