package de.dmnsoftware.mako.edifact.internal.application;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.mako.edifact.api.GeleseneNachricht;
import de.dmnsoftware.mako.edifact.api.InterchangeAbgebrochen;
import de.dmnsoftware.mako.edifact.api.InterchangeGelesen;
import de.dmnsoftware.mako.edifact.api.InterchangeUnlesbar;
import de.dmnsoftware.mako.edifact.internal.application.Interchanges.Anlage;
import de.dmnsoftware.mako.edifact.internal.domain.Eingangsleser;
import de.dmnsoftware.mako.edifact.internal.domain.Einlesung;
import de.dmnsoftware.mako.edifact.internal.domain.Interchangestatus;
import de.dmnsoftware.mako.transport.api.DateiEmpfangen;
import de.dmnsoftware.mako.transport.api.Eingangsdateien;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class InterchangeEinlesen {

  private final Eingangsdateien dateien;
  private final Interchanges interchanges;
  private final Mandantenregeln regeln;
  private final ApplicationEventPublisher ereignisse;
  private final Clock uhr;

  InterchangeEinlesen(
      Eingangsdateien dateien,
      Interchanges interchanges,
      Mandantenregeln regeln,
      ApplicationEventPublisher ereignisse,
      Clock uhr) {
    this.dateien = dateien;
    this.interchanges = interchanges;
    this.regeln = regeln;
    this.ereignisse = ereignisse;
    this.uhr = uhr;
  }

  @ApplicationModuleListener
  void einlesen(DateiEmpfangen datei) {
    var id = UUID.randomUUID();
    var jetzt = Instant.now(uhr);
    switch (lesen(datei)) {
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
                  List.of(unlesbar.befund())));
        }
      }
      case Einlesung.Abgebrochen abgebrochen -> {
        if (interchanges.ohneKopfAnlegen(
            id, datei.mandant(), datei.eingang(), Interchangestatus.ABGEBROCHEN, jetzt)) {
          ereignisse.publishEvent(
              new InterchangeAbgebrochen(
                  id, datei.eingang(), datei.mandant(), abgebrochen.grund()));
        }
      }
    }
  }

  private Einlesung lesen(DateiEmpfangen datei) {
    var eigene =
        regeln.marktpartner(datei.mandant()).stream()
            .map(MarktpartnerId::id)
            .collect(Collectors.toUnmodifiableSet());
    byte[] inhalt;
    try (var eingabe = dateien.oeffnen(datei.eingang())) {
      inhalt = eingabe.readAllBytes();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    var lauf = new FutureTask<>(() -> Eingangsleser.lesen(inhalt, eigene));
    Thread.ofVirtual().name("einlesen-" + datei.eingang()).start(lauf);
    try {
      return lauf.get(regeln.lesezeit().toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      lauf.cancel(true);
      return new Einlesung.Abgebrochen("Lesezeit von " + regeln.lesezeit() + " überschritten");
    } catch (InterruptedException e) {
      lauf.cancel(true);
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Einlesen unterbrochen", e);
    } catch (ExecutionException e) {
      throw new IllegalStateException("Einlesen fehlgeschlagen", e.getCause());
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
}
