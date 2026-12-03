package de.dmnsoftware.simulator.postfach;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class DateisystemPostfach implements Postfach {

  private static final Pattern DATEINAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,199}");

  private final Path kanal;

  private final long hoechstgroesse;

  public DateisystemPostfach(Path kanal, long hoechstgroesse) {
    this.kanal = kanal;
    this.hoechstgroesse = hoechstgroesse;
  }

  @Override
  public List<Datei> abholen(int hoechstens) {
    var ausgang = ordner("ausgang");
    List<Path> kandidaten;
    try (var dateien = Files.list(ausgang)) {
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
    var abgeholt = new ArrayList<Datei>();
    for (var datei : kandidaten) {
      try {
        if (Files.size(datei) <= hoechstgroesse) {
          abgeholt.add(new Datei(datei.getFileName().toString(), Files.readAllBytes(datei)));
        }
        Files.move(datei, ordner("abgeholt").resolve(datei.getFileName()), ATOMIC_MOVE);
      } catch (NoSuchFileException e) {
        continue;
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
    return abgeholt;
  }

  @Override
  public void ablegen(String dateiname, byte[] inhalt) {
    if (!DATEINAME.matcher(dateiname).matches() || dateiname.endsWith(".tmp")) {
      throw new IllegalArgumentException("Unzulässiger Dateiname");
    }
    var eingang = ordner("eingang");
    var entwurf = eingang.resolve(dateiname + ".tmp");
    try {
      Files.write(entwurf, inhalt);
      Files.move(entwurf, eingang.resolve(dateiname), ATOMIC_MOVE);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private Path ordner(String art) {
    try {
      return Files.createDirectories(kanal.resolve(art));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static boolean uebergehen(String name) {
    return name.startsWith(".") || name.endsWith(".tmp");
  }
}
