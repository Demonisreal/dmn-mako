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
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.PriorityQueue;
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
  public List<Abholung> anstehend(Kanal kanal, int hoechstens) {
    var eingang = ordner(kanal, "eingang");
    List<Path> kandidaten;
    try (var dateien =
        Files.newDirectoryStream(
            eingang,
            datei ->
                !uebergehen(datei.getFileName().toString())
                    && Files.isRegularFile(datei, NOFOLLOW_LINKS))) {
      kandidaten = kleinste(dateien, hoechstens);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    List<Abholung> abholungen = new ArrayList<>();
    for (var datei : kandidaten) {
      groesse(datei)
          .ifPresent(groesse -> {
            var name = datei.getFileName().toString();
            abholungen.add(new Abholung(name, kanal.name() + "/" + quelle(name), groesse));
          });
    }
    return abholungen;
  }

  @Override
  public Optional<byte[]> lesen(Kanal kanal, Abholung abholung, long hoechstgroesse) {
    var datei = ordner(kanal, "eingang").resolve(abholung.datei());
    try (var eingabe = Files.newInputStream(datei, NOFOLLOW_LINKS)) {
      return Optional.of(eingabe.readNBytes(Math.toIntExact(hoechstgroesse + 1)));
    } catch (NoSuchFileException e) {
      return Optional.empty();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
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

  static List<Path> kleinste(Iterable<Path> eintraege, int hoechstens) {
    var kleinste = new PriorityQueue<Path>(Comparator.reverseOrder());
    for (var eintrag : eintraege) {
      kleinste.add(eintrag);
      if (kleinste.size() > hoechstens) {
        kleinste.poll();
      }
    }
    return kleinste.stream().sorted().toList();
  }

  private static Optional<Long> groesse(Path datei) {
    try {
      var attribute = Files.readAttributes(datei, BasicFileAttributes.class, NOFOLLOW_LINKS);
      return attribute.isRegularFile() ? Optional.of(attribute.size()) : Optional.empty();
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
