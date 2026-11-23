package de.dmnsoftware.edifact.testdaten;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import java.util.Random;

public final class Testkennungen {

  private static final String ALPHANUMERISCH = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";

  private final Random zufall;

  public Testkennungen(long saat) {
    this.zufall = new Random(saat);
  }

  public MaloId malo() {
    return MaloId.mitPruefziffer((4 + zufall.nextInt(6)) + ziffern(9));
  }

  public MeloId melo() {
    var rest = new StringBuilder();
    for (int i = 0; i < 31; i++) {
      rest.append(ALPHANUMERISCH.charAt(zufall.nextInt(ALPHANUMERISCH.length())));
    }
    return new MeloId("DE" + rest);
  }

  public MarktpartnerId codenummer() {
    return MarktpartnerId.mitPruefziffer("99" + zufall.nextInt(9) + ziffern(9), Vergabestelle.BDEW);
  }

  public String referenz() {
    return "T" + ziffern(13);
  }

  private String ziffern(int anzahl) {
    var ziffern = new StringBuilder();
    for (int i = 0; i < anzahl; i++) {
      ziffern.append(zufall.nextInt(10));
    }
    return ziffern.toString();
  }
}
