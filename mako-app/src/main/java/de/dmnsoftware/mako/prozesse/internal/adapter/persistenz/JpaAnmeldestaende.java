package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import de.dmnsoftware.mako.prozesse.api.Vorgangsart;
import de.dmnsoftware.mako.prozesse.internal.application.Anmeldestaende;
import de.dmnsoftware.mako.prozesse.internal.application.Anmeldestand;
import de.dmnsoftware.mako.prozesse.internal.application.Anmeldestand.Stand;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnstatus;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class JpaAnmeldestaende implements Anmeldestaende {

  private final VorgangRepository vorgaenge;
  private final MarktlokationRepository marktlokationen;
  private final FristRepository fristen;
  private final VorgangsschrittRepository schritte;

  JpaAnmeldestaende(
      VorgangRepository vorgaenge,
      MarktlokationRepository marktlokationen,
      FristRepository fristen,
      VorgangsschrittRepository schritte) {
    this.vorgaenge = vorgaenge;
    this.marktlokationen = marktlokationen;
    this.fristen = fristen;
    this.schritte = schritte;
  }

  @Override
  public Optional<Anmeldestand> zumVorgang(UUID id) {
    return vorgaenge
        .findById(id)
        .filter(vorgang -> vorgang.art().equals(Vorgangsart.LIEFERBEGINN.name()))
        .map(this::stand);
  }

  private Anmeldestand stand(VorgangEntity vorgang) {
    var status = Lieferbeginnstatus.valueOf(vorgang.status());
    var inKlaerung =
        !vorgang.abgeschlossen()
            && fristen.findByVorgang(vorgang.id()).stream()
                .anyMatch(frist -> frist.status().equals("ABGELAUFEN"));
    var stand =
        inKlaerung
            ? Stand.IN_KLAERUNG
            : switch (status) {
              case ANGELEGT -> Stand.ANGELEGT;
              case GESENDET -> Stand.GESENDET;
              case ANERKANNT -> Stand.ANERKANNT;
              case ZUGEORDNET -> Stand.BESTAETIGT;
              case ABGELEHNT -> Stand.ABGELEHNT;
              case ABGEWIESEN -> Stand.ABGEWIESEN;
            };
    Optional<Anmeldestand.Ablehnung> ablehnung =
        switch (status) {
          case ABGELEHNT, ABGEWIESEN ->
              schritte.findByVorgangOrderByNummer(vorgang.id()).reversed().stream()
                  .flatMap(schritt -> Optional.ofNullable(schritt.details().get("code")).stream())
                  .findFirst()
                  .map(Anmeldestand.Ablehnung::new);
          default -> Optional.empty();
        };
    return new Anmeldestand(
        vorgang.id(),
        marktlokationen.findById(vorgang.marktlokation()).orElseThrow().malo(),
        vorgang.zuordnungsbeginn(),
        stand,
        ablehnung,
        vorgang.geaendertUm());
  }
}
