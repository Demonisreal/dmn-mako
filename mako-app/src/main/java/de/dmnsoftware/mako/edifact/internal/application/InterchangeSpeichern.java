package de.dmnsoftware.mako.edifact.internal.application;

import de.dmnsoftware.mako.edifact.api.ContrlEmpfangen;
import de.dmnsoftware.mako.edifact.api.GeleseneNachricht;
import de.dmnsoftware.mako.edifact.api.InterchangeAbgebrochen;
import de.dmnsoftware.mako.edifact.api.InterchangeGelesen;
import de.dmnsoftware.mako.edifact.api.InterchangeUnlesbar;
import de.dmnsoftware.mako.edifact.internal.application.Interchanges.Anlage;
import de.dmnsoftware.mako.edifact.internal.domain.Contrlbezug;
import de.dmnsoftware.mako.edifact.internal.domain.Einlesung;
import de.dmnsoftware.mako.edifact.internal.domain.Interchangestatus;
import de.dmnsoftware.mako.transport.api.DateiEmpfangen;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class InterchangeSpeichern {

  private final Interchanges interchanges;
  private final ApplicationEventPublisher ereignisse;
  private final Clock uhr;

  InterchangeSpeichern(Interchanges interchanges, ApplicationEventPublisher ereignisse, Clock uhr) {
    this.interchanges = interchanges;
    this.ereignisse = ereignisse;
    this.uhr = uhr;
  }

  @Transactional
  public void speichern(DateiEmpfangen datei, Einlesung einlesung) {
    var id = UUID.randomUUID();
    var jetzt = Instant.now(uhr);
    switch (einlesung) {
      case Einlesung.Gelesen gelesen -> gelesen(id, datei, gelesen, jetzt);
      case Einlesung.Unlesbar unlesbar -> {
        if (interchanges.ohneKopfAnlegen(
            id, datei.mandant(), datei.eingang(), Interchangestatus.UNLESBAR, jetzt)) {
          ereignisse.publishEvent(
              new InterchangeUnlesbar(
                  id,
                  datei.eingang(),
                  datei.mandant(),
                  datei.empfangenUm(),
                  unlesbar.unb(),
                  List.of(unlesbar.befund()),
                  unlesbar.nachrichtentyp()));
        }
      }
      case Einlesung.Abgebrochen abgebrochen -> {
        if (interchanges.ohneKopfAnlegen(
            id, datei.mandant(), datei.eingang(), Interchangestatus.ABGEBROCHEN, jetzt)) {
          ereignisse.publishEvent(
              new InterchangeAbgebrochen(
                  id, datei.eingang(), datei.mandant(), datei.empfangenUm(), abgebrochen.grund()));
        }
      }
    }
  }

  private void gelesen(UUID id, DateiEmpfangen datei, Einlesung.Gelesen gelesen, Instant jetzt) {
    var anlage =
        interchanges.gelesenAnlegen(
            id, datei.mandant(), datei.eingang(), gelesen.kopf(), gelesen.kopfdaten(), jetzt);
    if (anlage == Anlage.VORHANDEN) {
      return;
    }
    var nachrichten = new ArrayList<GeleseneNachricht>();
    for (var ausschnitt : gelesen.nachrichten()) {
      var nachricht = UUID.randomUUID();
      interchanges.nachrichtAnlegen(nachricht, datei.mandant(), id, ausschnitt);
      nachrichten.add(
          new GeleseneNachricht(
              nachricht,
              ausschnitt.position(),
              ausschnitt.kennung(),
              ausschnitt.referenz(),
              ausschnitt.geschaeftsvorfaelle()));
    }
    if (anlage == Anlage.NEU) {
      contrlZuordnen(id, datei, gelesen);
    }
    ereignisse.publishEvent(
        new InterchangeGelesen(
            id,
            datei.eingang(),
            datei.mandant(),
            datei.empfangenUm(),
            gelesen.alsUnb(),
            anlage == Anlage.DUBLETTE,
            nachrichten));
  }

  private void contrlZuordnen(UUID id, DateiEmpfangen datei, Einlesung.Gelesen gelesen) {
    for (var ausschnitt : gelesen.nachrichten()) {
      Contrlbezug.aus(gelesen, ausschnitt)
          .ifPresent(antwort ->
              interchanges
                  .auftragZu(
                      datei.mandant(),
                      antwort.absender().id(),
                      gelesen.kopf().absender().id(),
                      antwort.datenaustauschreferenz())
                  .ifPresent(auftrag ->
                      ereignisse.publishEvent(
                          new ContrlEmpfangen(
                              id,
                              datei.mandant(),
                              auftrag,
                              antwort.datenaustauschreferenz(),
                              antwort.aktion(),
                              datei.empfangenUm()))));
    }
  }
}
