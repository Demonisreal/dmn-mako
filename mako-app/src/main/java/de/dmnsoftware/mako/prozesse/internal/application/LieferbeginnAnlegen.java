package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.mako.plattform.mandant.Mandantenkontext;
import de.dmnsoftware.mako.prozesse.api.VorgangGestartet;
import de.dmnsoftware.mako.prozesse.api.Vorgangsart;
import de.dmnsoftware.mako.prozesse.internal.domain.frist.Fristenrechner;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Lieferbeginn;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LieferbeginnAnlegen {

  public static final class OffeneAnmeldung extends RuntimeException {

    private final UUID vorgang;

    OffeneAnmeldung(UUID vorgang) {
      super("Für Marktlokation und Beginn läuft schon eine Anmeldung");
      this.vorgang = vorgang;
    }

    public UUID vorgang() {
      return vorgang;
    }
  }

  private final Vorgaenge vorgaenge;
  private final Marktlokationen marktlokationen;
  private final Nachrichtenversand versand;
  private final Vorgangsfuehrung fuehrung;
  private final Fristenrechner rechner;
  private final ApplicationEventPublisher ereignisse;
  private final Clock uhr;

  LieferbeginnAnlegen(
      Vorgaenge vorgaenge,
      Marktlokationen marktlokationen,
      Nachrichtenversand versand,
      Vorgangsfuehrung fuehrung,
      Fristenrechner rechner,
      ApplicationEventPublisher ereignisse,
      Clock uhr) {
    this.vorgaenge = vorgaenge;
    this.marktlokationen = marktlokationen;
    this.versand = versand;
    this.fuehrung = fuehrung;
    this.rechner = rechner;
    this.ereignisse = ereignisse;
    this.uhr = uhr;
  }

  @Transactional
  public UUID anlegen(Anmeldung anmeldung) {
    var jetzt = Instant.now(uhr);
    var mandant = Mandantenkontext.aktueller().orElseThrow();
    var marktlokation =
        marktlokationen
            .zurMalo(anmeldung.malo())
            .orElseGet(() -> marktlokationen.anlegen(anmeldung.malo(), anmeldung.netzbetreiber()));
    vorgaenge
        .offenerLieferbeginn(marktlokation.id(), anmeldung.zuordnungsbeginn())
        .ifPresent(offen -> {
          throw new OffeneAnmeldung(offen);
        });
    var id = UUID.randomUUID();
    var kopf =
        new Vorgangskopf(
            id,
            mandant,
            Vorgangsart.LIEFERBEGINN,
            marktlokation,
            anmeldung.netzbetreiber(),
            Vorgangsnummern.neu(id),
            jetzt,
            Optional.of(anmeldung.kundennummer()),
            anmeldung.vertragsbindungBis());
    var eroeffnung = Lieferbeginn.anlegen(anmeldung.zuordnungsbeginn(), jetzt, rechner);
    var prozess = new Prozess.Beginn(kopf, eroeffnung.vorgang());
    vorgaenge.anlegen(prozess, eroeffnung.aktionen(), jetzt);
    vorgaenge.verweisen(id, Referenzart.VORGANGSNUMMER_EIGEN, "", kopf.vorgangsnummer());
    var auftrag = versand.anmeldung(prozess, anmeldung);
    vorgaenge.verweisen(id, Referenzart.VERSANDAUFTRAG, "", auftrag.toString());
    fuehrung.ausfuehren(prozess, eroeffnung.aktionen(), Optional.empty(), jetzt);
    ereignisse.publishEvent(
        new VorgangGestartet(
            UUID.randomUUID(),
            mandant,
            id,
            Vorgangsart.LIEFERBEGINN,
            anmeldung.malo(),
            anmeldung.zuordnungsbeginn(),
            jetzt));
    return id;
  }
}
