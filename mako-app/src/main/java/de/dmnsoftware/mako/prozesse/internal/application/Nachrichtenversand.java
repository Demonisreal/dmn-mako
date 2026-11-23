package de.dmnsoftware.mako.prozesse.internal.application;

import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.nachricht.Contrl;
import de.dmnsoftware.edifact.nachricht.Utilmd;
import de.dmnsoftware.mako.edifact.api.Umschlag;
import de.dmnsoftware.mako.edifact.api.UtilmdZumVersand;
import de.dmnsoftware.mako.prozesse.internal.domain.nachricht.Anmeldungsbau;
import de.dmnsoftware.mako.prozesse.internal.domain.nachricht.Beendigungsantwortbau;
import de.dmnsoftware.mako.prozesse.internal.domain.nachricht.Briefkopf;
import de.dmnsoftware.mako.pruefung.api.Ausgangsbefund;
import de.dmnsoftware.mako.pruefung.api.Ausgangspruefung;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
class Nachrichtenversand {

  private final Ausgangspruefung pruefung;
  private final Vorgaenge vorgaenge;
  private final ApplicationEventPublisher ereignisse;

  Nachrichtenversand(
      Ausgangspruefung pruefung, Vorgaenge vorgaenge, ApplicationEventPublisher ereignisse) {
    this.pruefung = pruefung;
    this.vorgaenge = vorgaenge;
    this.ereignisse = ereignisse;
  }

  void anmeldung(Prozess.Beginn prozess, Anmeldung anmeldung, Instant jetzt) {
    var auftrag = UUID.randomUUID();
    var kopf = prozess.kopf();
    senden(
        kopf,
        auftrag,
        Anmeldungsbau.bauen(
            briefkopf(kopf, auftrag, jetzt),
            kopf.vorgangsnummer(),
            new MaloId(kopf.marktlokation().malo()),
            prozess.automat().zuordnungsbeginn(),
            anmeldung.grund(),
            anmeldung.kundenart(),
            anmeldung.kunde(),
            anmeldung.korrespondenzanschrift(),
            anmeldung.bilanzkreis()));
  }

  void beendigungsantwort(Prozess.Ende prozess, Utilmd.Vorgang anfrage, Instant jetzt) {
    var auftrag = UUID.randomUUID();
    var kopf = prozess.kopf();
    senden(
        kopf,
        auftrag,
        Beendigungsantwortbau.bauen(
            briefkopf(kopf, auftrag, jetzt),
            kopf.vorgangsnummer(),
            new MaloId(kopf.marktlokation().malo()),
            anfrage.vorgangsnummer(),
            anfrage.transaktionsgrund().orElseThrow().grund(),
            prozess.automat().entscheidung()));
  }

  private void senden(Vorgangskopf kopf, UUID auftrag, Utilmd utilmd) {
    if (pruefung.pruefe(kopf.mandant(), utilmd) instanceof Ausgangsbefund.Fehlerhaft fehlerhaft) {
      throw new IllegalStateException(
          utilmd.vorgaenge().getFirst().pruefidentifikator().alsText()
              + " verstößt gegen "
              + fehlerhaft.regelstand()
              + ": "
              + fehlerhaft.verstoesse().stream()
                  .map(verstoss -> verstoss.fehlercode() + " " + verstoss.fehlerort())
                  .collect(Collectors.joining(", ")));
    }
    vorgaenge.verweisen(kopf.id(), Referenzart.DOKUMENTNUMMER, "", utilmd.dokumentennummer());
    vorgaenge.verweisen(kopf.id(), Referenzart.VERSANDAUFTRAG, "", auftrag.toString());
    ereignisse.publishEvent(
        new UtilmdZumVersand(
            auftrag,
            kopf.mandant(),
            new Umschlag(utilmd.absender(), Contrl.Partnerangabe.aus(utilmd.empfaenger())),
            utilmd));
  }

  private static Briefkopf briefkopf(Vorgangskopf kopf, UUID auftrag, Instant jetzt) {
    return new Briefkopf(
        kennung(kopf.mandant()),
        kennung(kopf.gegenpartei()),
        "D" + auftrag.toString().replace("-", "").substring(0, 20).toUpperCase(Locale.ROOT),
        jetzt.truncatedTo(ChronoUnit.MINUTES));
  }

  private static MarktpartnerId kennung(String id) {
    if (id.startsWith("99")) {
      return new MarktpartnerId(id, Vergabestelle.BDEW);
    }
    return new MarktpartnerId(id, id.startsWith("98") ? Vergabestelle.DVGW : Vergabestelle.GS1);
  }
}
