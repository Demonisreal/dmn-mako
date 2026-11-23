package de.dmnsoftware.mako.pruefung.internal.domain.struktur;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

public record Migstruktur(String typ, Optional<String> vorgang, List<Strukturelement> inhalt) {

  public Migstruktur {
    inhalt = List.copyOf(inhalt);
  }

  public Optional<Strukturelement> element(String nr) {
    return alle(inhalt).filter(element -> element.ausloeser().nr().equals(nr)).findFirst();
  }

  private static Stream<Strukturelement> alle(List<Strukturelement> elemente) {
    return elemente.stream()
        .flatMap(element ->
            switch (element) {
              case Segmentdefinition segment -> Stream.of(segment);
              case Gruppendefinition gruppe ->
                  Stream.concat(
                      Stream.of(gruppe), alle(gruppe.inhalt().subList(1, gruppe.inhalt().size())));
            });
  }

  public Gruppendefinition wurzel() {
    return new Gruppendefinition(typ, Migstatus.M, 1, inhalt);
  }
}
