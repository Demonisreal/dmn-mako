package de.dmnsoftware.mako.transport.internal.adapter;

import de.dmnsoftware.mako.transport.api.Kanal;
import de.dmnsoftware.mako.transport.internal.application.Eingangskanal;
import de.dmnsoftware.mako.transport.internal.application.Kanalregeln;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.Name;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties("mako.transport")
record Transportkonfiguration(
    @DefaultValue("/var/lib/mako/austausch") Path verzeichnis,
    @DefaultValue("2s") Duration takt,
    @DefaultValue("20") int abholung,
    @DefaultValue("64MB") DataSize budgetJeTakt,
    @Name("kanaele") @DefaultValue List<Kanalangabe> kanalangaben)
    implements Kanalregeln {

  private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9-]{0,62}");
  private static final Pattern MP_ID = Pattern.compile("[0-9]{13}");

  record Kanalangabe(String name, String mandant, @DefaultValue List<String> absender) {

    Kanalangabe {
      if (name == null || !NAME.matcher(name).matches()) {
        throw new IllegalArgumentException("Kanalname nur aus a-z, 0-9 und -");
      }
      if (mandant == null || mandant.isBlank()) {
        throw new IllegalArgumentException("Kanal " + name + " ohne Mandant");
      }
      if (absender.isEmpty() || !absender.stream().allMatch(id -> MP_ID.matcher(id).matches())) {
        throw new IllegalArgumentException("Kanal " + name + " braucht MP-IDs als Absender");
      }
    }
  }

  Transportkonfiguration {
    if (abholung < 1) {
      throw new IllegalArgumentException("Mindestens eine Datei je Takt");
    }
    if (budgetJeTakt.toBytes() < 1) {
      throw new IllegalArgumentException("Budget je Takt muss positiv sein");
    }
    Set<String> namen = new HashSet<>();
    for (var kanal : kanalangaben) {
      if (!namen.add(kanal.name())) {
        throw new IllegalArgumentException("Kanal " + kanal.name() + " doppelt");
      }
    }
  }

  @Override
  public long budget() {
    return budgetJeTakt.toBytes();
  }

  @Override
  public List<Eingangskanal> kanaele() {
    return kanalangaben.stream()
        .map(kanal ->
            new Eingangskanal(
                kanal.mandant(), new Kanal(kanal.name(), Set.copyOf(kanal.absender()))))
        .toList();
  }
}
