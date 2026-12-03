package de.dmnsoftware.mako.transport.internal.adapter.dateisystem;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.WRITE;

import de.dmnsoftware.mako.transport.api.Kanal;
import de.dmnsoftware.mako.transport.internal.application.Abholung;
import de.dmnsoftware.mako.transport.internal.application.Austausch;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

public class DateisystemAustausch implements Austausch {

  private static final Pattern DATEINAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,199}");
  private static final int QUELLE_LAENGE = 120;

  private final Path verzeichnis;

  public DateisystemAustausch(Path verzeichnis) {
    this.verzeichnis = verzeichnis;
  }

  @Override
  public List<Abholung> abholen(Kanal kanal, int hoechstens, long hoechstgroesse) {
    var eingang = ordner(kanal, "eingang");
    List<Path> kandidaten;
    try (var dateien = Files.list(eingang)) {
      kandidaten =
          dateien
              .filter(datei -> Files.isRegularFile(datei, NOFOLLOW_LINKS))
              .filter(datei -> !uebergehen(datei.getFileName().toString()))
              .sorted()
              .limit(hoechstens)
              .toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    List<Abholung> abholungen = new ArrayList<>();
    for (var datei : kandidaten) {
      lesen(kanal, datei, hoechstgroesse).ifPresent(abholungen::add);
    }
    return abholungen;
  }

  @Override
  public void erledigt(Kanal kanal, Abholung abholung) {
    verschieben(kanal, abholung, "erledigt");
  }

  @Override
  public void abgewiesen(Kanal kanal, Abholung abholung) {
    verschieben(kanal, abholung, "abgewiesen");
  }

  @Override
  public void ablegen(Kanal kanal, String dateiname, byte[] inhalt) {
    if (!DATEINAME.matcher(dateiname).matches() || dateiname.endsWith(".tmp")) {
      throw new IllegalArgumentException("Unzulässiger Dateiname für den Versand");
    }
    var ausgang = ordner(kanal, "ausgang");
    var entwurf = ausgang.resolve(dateiname + ".tmp");
    try {
      Files.deleteIfExists(entwurf);
      try (var kanalDatei = FileChannel.open(entwurf, CREATE_NEW, WRITE)) {
        var puffer = ByteBuffer.wrap(inhalt);
        while (puffer.hasRemaining()) {
          kanalDatei.write(puffer);
        }
        kanalDatei.force(true);
      }
      Files.move(entwurf, ausgang.resolve(dateiname), ATOMIC_MOVE);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private Optional<Abholung> lesen(Kanal kanal, Path datei, long hoechstgroesse) {
    var name = datei.getFileName().toString();
    var quelle = kanal.name() + "/" + quelle(name);
    try {
      var attribute = Files.readAttributes(datei, BasicFileAttributes.class, NOFOLLOW_LINKS);
      if (!attribute.isRegularFile()) {
        return Optional.empty();
      }
      if (attribute.size() > hoechstgroesse) {
        return Optional.of(new Abholung(name, quelle, attribute.size(), Optional.empty()));
      }
      byte[] inhalt;
      try (var eingabe = Files.newInputStream(datei, NOFOLLOW_LINKS)) {
        inhalt = eingabe.readNBytes(Math.toIntExact(hoechstgroesse + 1));
      }
      if (inhalt.length > hoechstgroesse) {
        return Optional.of(new Abholung(name, quelle, inhalt.length, Optional.empty()));
      }
      return Optional.of(new Abholung(name, quelle, inhalt.length, Optional.of(inhalt)));
    } catch (NoSuchFileException e) {
      return Optional.empty();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private void verschieben(Kanal kanal, Abholung abholung, String ziel) {
    var quelle = ordner(kanal, "eingang").resolve(abholung.datei());
    var nach = ordner(kanal, ziel).resolve(UUID.randomUUID() + "_" + abholung.datei());
    try {
      Files.move(quelle, nach, ATOMIC_MOVE);
    } catch (NoSuchFileException e) {
      return;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private Path ordner(Kanal kanal, String art) {
    var ordner = verzeichnis.resolve(kanal.name()).resolve(art);
    try {
      Files.createDirectories(ordner);
      var erwartet = verzeichnis.toRealPath().resolve(kanal.name()).resolve(art);
      if (!ordner.toRealPath().equals(erwartet)) {
        throw new IllegalStateException("Kanalordner " + ordner + " ist ein Verweis");
      }
      return ordner;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static boolean uebergehen(String name) {
    return name.startsWith(".") || name.endsWith(".tmp");
  }

  private static String quelle(String name) {
    var sicher = name.replaceAll("[^A-Za-z0-9._-]", "_");
    return sicher.substring(0, Math.min(sicher.length(), QUELLE_LAENGE));
  }
}
