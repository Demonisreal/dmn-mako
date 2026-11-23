package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import de.dmnsoftware.mako.prozesse.internal.application.Fristen;
import de.dmnsoftware.mako.prozesse.internal.application.Fristzeile;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristart;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class JpaFristen implements Fristen {

  private final FristRepository fristen;

  JpaFristen(FristRepository fristen) {
    this.fristen = fristen;
  }

  @Override
  public Optional<Fristzeile> sperren(UUID frist) {
    return fristen
        .sperren(frist)
        .map(zeile ->
            new Fristzeile(
                zeile.id(),
                zeile.vorgang(),
                Fristart.valueOf(zeile.art()),
                zeile.status().equals("ERINNERT"),
                Optional.ofNullable(zeile.faelligUm()),
                Optional.ofNullable(zeile.erinnernUm())));
  }

  @Override
  public void erinnert(UUID frist) {
    fristen
        .sperren(frist)
        .ifPresent(zeile -> {
          zeile.status("ERINNERT");
          fristen.save(zeile);
        });
  }
}
