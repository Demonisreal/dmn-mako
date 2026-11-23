package de.dmnsoftware.mako.messwerte.internal.adapter;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Period;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.Name;

@ConfigurationProperties("mako.messwerte")
public record Messwerteinstellungen(
    @DefaultValue Takte takte,
    @Name("import") @DefaultValue Importlauf importlauf,
    @DefaultValue Stornofrist storno,
    @DefaultValue Partitionsfenster partitionen,
    @DefaultValue Lueckenfenster lueckenlauf,
    @DefaultValue Plausibilitaet plausibilisierung,
    @DefaultValue Ersatzbildung ersatzwerte) {

  public record Takte(
      @DefaultValue("true") boolean aktiv,
      @Name("import") @DefaultValue("30s") Duration importtakt) {}

  public record Importlauf(@DefaultValue("50") int chunk) {

    public Importlauf {
      if (chunk < 1) {
        throw new IllegalArgumentException("Chunk braucht mindestens einen Posten");
      }
    }
  }

  public record Stornofrist(@DefaultValue("1h") Duration wartezeit) {}

  public record Partitionsfenster(
      @DefaultValue("P36M") Period zurueck, @DefaultValue("P3M") Period voraus) {}

  public record Lueckenfenster(@DefaultValue("40d") Duration fenster) {}

  public record Plausibilitaet(
      @DefaultValue Ausreissergrenzen ausreisser, @DefaultValue Sprunggrenzen verbrauchssprung) {}

  public record Ausreissergrenzen(
      @DefaultValue("10") BigDecimal faktor,
      @DefaultValue("2") BigDecimal abstand,
      @DefaultValue("8") int mindestwerte) {}

  public record Sprunggrenzen(
      @DefaultValue("5") BigDecimal faktor, @DefaultValue("30") BigDecimal abstand) {}

  public record Ersatzbildung(
      @DefaultValue("8") int interpolation, @DefaultValue("7d") Duration vergleichstag) {}
}
