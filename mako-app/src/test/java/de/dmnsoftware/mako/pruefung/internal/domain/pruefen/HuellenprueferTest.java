package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class HuellenprueferTest {

  @Test
  void eineNachrichtIstInOrdnung() {
    assertThat(Huellenpruefer.pruefe(List.of(eintrag(55078)))).isEmpty();
    assertThat(Huellenpruefer.pruefe(List.of(eintrag(13017), eintrag(13017)))).isEmpty();
  }

  @Test
  void verletzteHuellregeln() {
    assertThat(Huellenpruefer.pruefe(List.of(eintrag(55078), eintrag(55080))))
        .hasValue("UTILMD mit 2 Nachrichten in einer Datei");
    assertThat(Huellenpruefer.pruefe(List.of(eintrag(55078), eintrag(13017))))
        .hasValueSatisfying(grund -> assertThat(grund).startsWith("Nachrichtentypen gemischt"));
    assertThat(Huellenpruefer.pruefe(List.of(eintrag(13017), eintrag(13025))))
        .hasValue("MSCONS mit verschiedenen Prüfidentifikatoren in einer Datei");
  }

  @Test
  void msconsOhnePidZaehltNichtAlsAndereSorte() {
    var ohnePid = Huelleneintrag.von(Pruefumgebung.minimalnachricht(13017));
    var ohne = new Huelleneintrag(ohnePid.typ(), Optional.empty(), ohnePid.dokumentenname());

    assertThat(Huellenpruefer.pruefe(List.of(eintrag(13017), ohne, eintrag(13017)))).isEmpty();
  }

  @Test
  void zweiFehlermeldungenInEinerAperakDatei() {
    var fehler = new Huelleneintrag("APERAK", Optional.empty(), Optional.of("313"));
    var anerkennung = new Huelleneintrag("APERAK", Optional.empty(), Optional.of("312"));

    assertThat(Huellenpruefer.pruefe(List.of(fehler, anerkennung, anerkennung))).isEmpty();
    assertThat(Huellenpruefer.pruefe(List.of(fehler, fehler)))
        .hasValue("mehrere APERAK mit BGM 313 in einer Datei");
  }

  private static Huelleneintrag eintrag(int pid) {
    return Huelleneintrag.von(Pruefumgebung.minimalnachricht(pid));
  }
}
