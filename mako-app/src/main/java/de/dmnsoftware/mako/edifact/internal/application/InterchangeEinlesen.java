package de.dmnsoftware.mako.edifact.internal.application;

import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.mako.edifact.api.Abbruchgrund;
import de.dmnsoftware.mako.edifact.internal.domain.Eingangsleser;
import de.dmnsoftware.mako.edifact.internal.domain.Einlesung;
import de.dmnsoftware.mako.transport.api.DateiEmpfangen;
import de.dmnsoftware.mako.transport.api.Eingangsdateien;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class InterchangeEinlesen {

  private final Eingangsdateien dateien;
  private final Mandantenregeln regeln;
  private final InterchangeSpeichern speichern;

  InterchangeEinlesen(
      Eingangsdateien dateien, Mandantenregeln regeln, InterchangeSpeichern speichern) {
    this.dateien = dateien;
    this.regeln = regeln;
    this.speichern = speichern;
  }

  @Async
  @TransactionalEventListener
  void einlesen(DateiEmpfangen datei) {
    speichern.speichern(datei, lesen(datei));
  }

  private Einlesung lesen(DateiEmpfangen datei) {
    var eigene =
        regeln.marktpartner(datei.mandant()).stream()
            .map(MarktpartnerId::id)
            .collect(Collectors.toUnmodifiableSet());
    byte[] inhalt;
    try (var eingabe = dateien.oeffnen(datei.mandant(), datei.eingang())) {
      inhalt = eingabe.readAllBytes();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    var grenzen = regeln.lesegrenzen();
    var lauf = new FutureTask<>(() -> Eingangsleser.lesen(inhalt, eigene, grenzen));
    Thread.ofVirtual().name("einlesen-" + datei.eingang()).start(lauf);
    try {
      return lauf.get(regeln.lesezeit().toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      lauf.cancel(true);
      return new Einlesung.Abgebrochen(Abbruchgrund.LESEZEIT_UEBERSCHRITTEN);
    } catch (InterruptedException e) {
      lauf.cancel(true);
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Einlesen unterbrochen", e);
    } catch (ExecutionException e) {
      throw new IllegalStateException("Einlesen fehlgeschlagen", e.getCause());
    }
  }
}
