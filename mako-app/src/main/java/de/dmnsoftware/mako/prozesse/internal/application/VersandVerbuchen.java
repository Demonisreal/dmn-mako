package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.mako.edifact.api.ContrlEmpfangen;
import de.dmnsoftware.mako.edifact.api.NachrichtVersendet;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginnereignis;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferende.Lieferendeereignis;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VersandVerbuchen {

  private final Vorgaenge vorgaenge;
  private final Vorgangsfuehrung fuehrung;
  private final Clock uhr;

  VersandVerbuchen(Vorgaenge vorgaenge, Vorgangsfuehrung fuehrung, Clock uhr) {
    this.vorgaenge = vorgaenge;
    this.fuehrung = fuehrung;
    this.uhr = uhr;
  }

  @Transactional
  public void versendet(NachrichtVersendet versendet) {
    zumAuftrag(versendet.auftrag())
        .ifPresent(prozess ->
            fuehrung.anwenden(
                prozess,
                switch (prozess) {
                  case Prozess.Beginn _ ->
                      new Lieferbeginnereignis.Versendet(versendet.versendetUm());
                  case Prozess.Ende _ ->
                      new Lieferendeereignis.AntwortVersendet(versendet.versendetUm());
                },
                Optional.empty(),
                Optional.empty(),
                Instant.now(uhr)));
  }

  @Transactional
  public void contrl(ContrlEmpfangen contrl) {
    if (contrl.aktion() != Contrl.Aktion.ZURUECKGEWIESEN) {
      return;
    }
    zumAuftrag(contrl.auftrag())
        .ifPresent(prozess ->
            fuehrung.anwenden(
                prozess,
                switch (prozess) {
                  case Prozess.Beginn _ -> new Lieferbeginnereignis.Abgewiesen();
                  case Prozess.Ende _ -> new Lieferendeereignis.AntwortAbgewiesen();
                },
                Optional.empty(),
                Optional.of("CONTRL"),
                Instant.now(uhr)));
  }

  private Optional<Prozess> zumAuftrag(UUID auftrag) {
    return vorgaenge
        .zurReferenz(Referenzart.VERSANDAUFTRAG, "", auftrag.toString())
        .flatMap(vorgaenge::laden);
  }
}
