package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Aktion;
import de.dmnsoftware.mako.prozesse.internal.domain.vorgang.Vorgangsschritt;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface Vorgaenge {

  void anlegen(Prozess prozess, List<Aktion> aktionen, Instant jetzt);

  void fortschreiben(
      Prozess prozess,
      Vorgangsschritt<?, ?> schritt,
      Optional<UUID> nachricht,
      Map<String, String> details,
      Instant jetzt);

  Optional<Prozess> laden(UUID vorgang);

  Optional<UUID> zurReferenz(Referenzart art, String partner, String wert);

  void verweisen(UUID vorgang, Referenzart art, String partner, String wert);

  Optional<UUID> offenerLieferbeginn(UUID marktlokation, LocalDate zuordnungsbeginn);

  Optional<UUID> offenesLieferende(UUID marktlokation);
}
