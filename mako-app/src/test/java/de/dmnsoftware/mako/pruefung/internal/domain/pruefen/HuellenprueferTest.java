package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class HuellenprueferTest {

  @Test
  void eineNachrichtIstInOrdnung() {
    assertThat(Huellenpruefer.pruefe(List.of(Pruefumgebung.minimalnachricht(55078)))).isEmpty();
    assertThat(
            Huellenpruefer.pruefe(
                List.of(
                    Pruefumgebung.minimalnachricht(13017), Pruefumgebung.minimalnachricht(13017))))
        .isEmpty();
  }

  @Test
  void verletzteHuellregeln() {
    assertThat(
            Huellenpruefer.pruefe(
                List.of(
                    Pruefumgebung.minimalnachricht(55078), Pruefumgebung.minimalnachricht(55080))))
        .hasValue("UTILMD mit 2 Nachrichten in einer Datei");
    assertThat(
            Huellenpruefer.pruefe(
                List.of(
                    Pruefumgebung.minimalnachricht(55078), Pruefumgebung.minimalnachricht(13017))))
        .hasValueSatisfying(grund -> assertThat(grund).startsWith("Nachrichtentypen gemischt"));
    assertThat(
            Huellenpruefer.pruefe(
                List.of(
                    Pruefumgebung.minimalnachricht(13017), Pruefumgebung.minimalnachricht(13025))))
        .hasValue("MSCONS mit verschiedenen Prüfidentifikatoren in einer Datei");
  }
}
