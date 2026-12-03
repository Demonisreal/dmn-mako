package de.dmnsoftware.mako.klaerfall.internal.application;

import de.dmnsoftware.mako.klaerfall.internal.domain.Bezugsart;
import de.dmnsoftware.mako.klaerfall.internal.domain.Klaerfall;
import de.dmnsoftware.mako.klaerfall.internal.domain.Klaerfrist;
import de.dmnsoftware.mako.klaerfall.internal.domain.Prioritaet;
import de.dmnsoftware.mako.klaerfall.internal.domain.Ursache;
import de.dmnsoftware.mako.prozesse.api.FristAbgelaufen;
import de.dmnsoftware.mako.prozesse.api.FristLaeuftAb;
import de.dmnsoftware.mako.prozesse.api.VorgangAbgeschlossen;
import de.dmnsoftware.mako.prozesse.api.VorgangInKlaerung;
import de.dmnsoftware.mako.prozesse.api.VorgangWiedereroeffnet;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class VorgangsklaerungAnlegen {

  private static final String WIEDEREROEFFNET = "Vorgang wiedereröffnet";

  private final Klaerfaelle klaerfaelle;
  private final Klaerfrist frist;
  private final Clock uhr;

  VorgangsklaerungAnlegen(Klaerfaelle klaerfaelle, Klaerfrist frist, Clock uhr) {
    this.klaerfaelle = klaerfaelle;
    this.frist = frist;
    this.uhr = uhr;
  }

  @ApplicationModuleListener
  void inKlaerung(VorgangInKlaerung klaerung) {
    var jetzt = Instant.now(uhr);
    var id = UUID.randomUUID();
    var angelegt =
        klaerfaelle.anlegen(
            new Klaerfall(
                id,
                klaerung.mandant(),
                Ursache.valueOf(klaerung.grund().name()),
                Prioritaet.valueOf(klaerung.prioritaet().name()),
                Bezugsart.VORGANG,
                klaerung.vorgang(),
                klaerung.code(),
                frist.einWerktag(jetzt),
                klaerung.ereignis(),
                jetzt));
    if (!angelegt) {
      return;
    }
    klaerung
        .abschluss()
        .ifPresent(abschluss ->
            klaerfaelle.hinweisAnhaengen(
                klaerung.mandant(),
                id,
                begruendung(abschluss),
                abschluss.ereignis(),
                abschluss.zeitpunkt()));
    klaerung
        .wiedereroeffnung()
        .ifPresent(eroeffnung ->
            klaerfaelle.hinweisAnhaengen(
                klaerung.mandant(),
                id,
                WIEDEREROEFFNET,
                eroeffnung.ereignis(),
                eroeffnung.zeitpunkt()));
  }

  @ApplicationModuleListener
  void fristLaeuftAb(FristLaeuftAb ablauf) {
    if (ablauf.eigenePflicht()) {
      fristklaerung(
          ablauf.mandant(),
          Ursache.FRIST_LAEUFT_AB,
          ablauf.vorgang(),
          ablauf.art().name(),
          ablauf.faelligUm(),
          ablauf.ereignis());
    }
  }

  @ApplicationModuleListener
  void fristAbgelaufen(FristAbgelaufen ablauf) {
    if (ablauf.eigenePflicht()) {
      fristklaerung(
          ablauf.mandant(),
          Ursache.FRIST_ABGELAUFEN,
          ablauf.vorgang(),
          ablauf.art().name(),
          ablauf.faelligUm(),
          ablauf.ereignis());
    }
  }

  @ApplicationModuleListener
  void abgeschlossen(VorgangAbgeschlossen abschluss) {
    hinweis(
        abschluss.mandant(),
        abschluss.vorgang(),
        begruendung(abschluss),
        abschluss.ereignis(),
        abschluss.zeitpunkt());
  }

  @ApplicationModuleListener
  void wiedereroeffnet(VorgangWiedereroeffnet eroeffnung) {
    hinweis(
        eroeffnung.mandant(),
        eroeffnung.vorgang(),
        WIEDEREROEFFNET,
        eroeffnung.ereignis(),
        eroeffnung.zeitpunkt());
  }

  private static String begruendung(VorgangAbgeschlossen abschluss) {
    return "Vorgang abgeschlossen: "
        + abschluss.ergebnis()
        + abschluss.grundcode().map(code -> " " + code).orElse("");
  }

  private void fristklaerung(
      String mandant, Ursache ursache, UUID vorgang, String art, Instant faelligUm, UUID ereignis) {
    klaerfaelle.anlegen(
        new Klaerfall(
            UUID.randomUUID(),
            mandant,
            ursache,
            ursache.prioritaet(),
            Bezugsart.VORGANG,
            vorgang,
            Optional.of(art),
            faelligUm,
            ereignis,
            Instant.now(uhr)));
  }

  private void hinweis(
      String mandant, UUID vorgang, String begruendung, UUID ereignis, Instant zeitpunkt) {
    for (var klaerfall : klaerfaelle.offeneZu(mandant, Bezugsart.VORGANG, vorgang)) {
      klaerfaelle.hinweisAnhaengen(mandant, klaerfall, begruendung, ereignis, zeitpunkt);
    }
  }
}
