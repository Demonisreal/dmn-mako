package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import de.dmnsoftware.mako.prozesse.internal.application.Marktlokation;
import de.dmnsoftware.mako.prozesse.internal.application.Marktlokationen;
import de.dmnsoftware.mako.prozesse.internal.domain.belieferung.Messtechnik;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class JpaMarktlokationen implements Marktlokationen {

  private final MarktlokationRepository marktlokationen;

  JpaMarktlokationen(MarktlokationRepository marktlokationen) {
    this.marktlokationen = marktlokationen;
  }

  @Override
  public Optional<Marktlokation> zurMalo(String malo) {
    return marktlokationen.findByMalo(malo).map(JpaMarktlokationen::marktlokation);
  }

  @Override
  public Marktlokation anlegen(String malo, String netzbetreiber) {
    return marktlokation(
        marktlokationen.save(
            new MarktlokationEntity(
                UUID.randomUUID(), malo, netzbetreiber, Messtechnik.UNBEKANNT.name())));
  }

  @Override
  public void meloMerken(UUID marktlokation, String melo) {
    var eintrag = marktlokationen.findById(marktlokation).orElseThrow();
    eintrag.meloMerken(melo);
    marktlokationen.save(eintrag);
  }

  private static Marktlokation marktlokation(MarktlokationEntity marktlokation) {
    return new Marktlokation(
        marktlokation.id(),
        marktlokation.malo(),
        marktlokation.netzbetreiber(),
        Messtechnik.valueOf(marktlokation.messtechnik()));
  }
}
