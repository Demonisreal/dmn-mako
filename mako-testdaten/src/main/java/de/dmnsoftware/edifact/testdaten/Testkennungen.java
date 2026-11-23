package de.dmnsoftware.edifact.testdaten;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.MeloId;
import de.dmnsoftware.edifact.kennung.NeloId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import java.util.List;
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
    return new MeloId("DE" + alphanumerisch(31));
  }

  public NeloId nelo() {
    return NeloId.mitPruefziffer("E" + alphanumerisch(9));
  }

  public MarktpartnerId codenummer() {
    return MarktpartnerId.mitPruefziffer("99" + zufall.nextInt(9) + ziffern(9), Vergabestelle.BDEW);
  }

  public String referenz() {
    return "T" + ziffern(13);
  }

  public int zahl(int von, int bis) {
    return von + zufall.nextInt(bis - von + 1);
  }

  public <T> T eines(List<T> auswahl) {
    return auswahl.get(zufall.nextInt(auswahl.size()));
  }

  private String alphanumerisch(int anzahl) {
    var zeichen = new StringBuilder();
    for (int i = 0; i < anzahl; i++) {
      zeichen.append(ALPHANUMERISCH.charAt(zufall.nextInt(ALPHANUMERISCH.length())));
    }
    return zeichen.toString();
  }

  private String ziffern(int anzahl) {
    var ziffern = new StringBuilder();
    for (int i = 0; i < anzahl; i++) {
      ziffern.append(zufall.nextInt(10));
    }
    return ziffern.toString();
  }
}
