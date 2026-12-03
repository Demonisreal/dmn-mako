package de.dmnsoftware.mako.klaerfall.internal.application;

import static java.nio.charset.StandardCharsets.UTF_8;

import de.dmnsoftware.mako.klaerfall.internal.domain.Bezugsart;
import de.dmnsoftware.mako.klaerfall.internal.domain.Klaerfall;
import de.dmnsoftware.mako.klaerfall.internal.domain.Klaerfrist;
import de.dmnsoftware.mako.klaerfall.internal.domain.Ursache;
import de.dmnsoftware.mako.pruefung.api.PruefungFehlgeschlagen;
import de.dmnsoftware.mako.transport.api.DateiAbgewiesen;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class KlaerfallAnlegen {

  private final Klaerfaelle klaerfaelle;
  private final Klaerfrist frist;
  private final Clock uhr;

  KlaerfallAnlegen(Klaerfaelle klaerfaelle, Klaerfrist frist, Clock uhr) {
    this.klaerfaelle = klaerfaelle;
    this.frist = frist;
    this.uhr = uhr;
  }

  @ApplicationModuleListener
  void pruefungFehlgeschlagen(PruefungFehlgeschlagen fehler) {
    var jetzt = Instant.now(uhr);
    var klaerfall =
        switch (fehler) {
          case PruefungFehlgeschlagen.UebertragungsdateiAbgelehnt abgelehnt ->
              klaerfall(
                  abgelehnt.mandant(),
                  Ursache.SYNTAXFEHLER,
                  Bezugsart.INTERCHANGE,
                  abgelehnt.interchange(),
                  Optional.empty(),
                  frist.einWerktag(jetzt),
                  quelle(fehler, 0),
                  jetzt);
          case PruefungFehlgeschlagen.UebertragungsdateiZurKlaerung klaerung ->
              klaerfall(
                  klaerung.mandant(),
                  Ursache.valueOf(klaerung.grund().name()),
                  Bezugsart.INTERCHANGE,
                  klaerung.interchange(),
                  Optional.empty(),
                  klaerung.faelligBis(),
                  quelle(fehler, 0),
                  jetzt);
          case PruefungFehlgeschlagen.NachrichtAbgelehnt abgelehnt ->
              klaerfall(
                  abgelehnt.mandant(),
                  Ursache.AHB_FEHLER,
                  Bezugsart.NACHRICHT,
                  abgelehnt.nachricht(),
                  codes(abgelehnt.fehlercodes()),
                  frist.einWerktag(jetzt),
                  quelle(fehler, 0),
                  jetzt);
          case PruefungFehlgeschlagen.GeschaeftsvorfallAbgelehnt abgelehnt ->
              klaerfall(
                  abgelehnt.mandant(),
                  abgelehnt
                      .grund()
                      .map(grund -> Ursache.valueOf(grund.name()))
                      .orElseGet(() -> Ursache.fuerFehlercodes(abgelehnt.fehlercodes())),
                  Bezugsart.NACHRICHT,
                  abgelehnt.nachricht(),
                  codes(abgelehnt.fehlercodes()),
                  frist.einWerktag(jetzt),
                  quelle(fehler, abgelehnt.position()),
                  jetzt);
          case PruefungFehlgeschlagen.GeschaeftsvorfallZurKlaerung klaerung ->
              klaerfall(
                  klaerung.mandant(),
                  Ursache.valueOf(klaerung.grund().name()),
                  Bezugsart.NACHRICHT,
                  klaerung.nachricht(),
                  Optional.empty(),
                  klaerung.faelligBis(),
                  quelle(fehler, klaerung.position()),
                  jetzt);
        };
    klaerfaelle.anlegen(klaerfall);
  }

  @ApplicationModuleListener
  void dateiAbgewiesen(DateiAbgewiesen datei) {
    var jetzt = Instant.now(uhr);
    klaerfaelle.anlegen(
        klaerfall(
            datei.mandant(),
            Ursache.DATEI_ZU_GROSS,
            Bezugsart.EINGANG,
            datei.eingang(),
            Optional.empty(),
            frist.einWerktag(jetzt),
            datei.ereignis(),
            jetzt));
  }

  private static Klaerfall klaerfall(
      String mandant,
      Ursache ursache,
      Bezugsart art,
      UUID bezug,
      Optional<String> code,
      Instant fristUm,
      UUID quelle,
      Instant jetzt) {
    return new Klaerfall(
        UUID.randomUUID(),
        mandant,
        ursache,
        ursache.prioritaet(),
        art,
        bezug,
        code,
        fristUm,
        quelle,
        jetzt);
  }

  private static Optional<String> codes(List<String> fehlercodes) {
    return fehlercodes.isEmpty() ? Optional.empty() : Optional.of(String.join(",", fehlercodes));
  }

  private static UUID quelle(PruefungFehlgeschlagen fehler, int position) {
    var schluessel =
        fehler.getClass().getSimpleName() + "|" + fehler.pruefergebnis() + "|" + position;
    return UUID.nameUUIDFromBytes(schluessel.getBytes(UTF_8));
  }
}
