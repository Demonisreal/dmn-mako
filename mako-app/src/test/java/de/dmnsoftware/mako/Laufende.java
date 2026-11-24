package de.dmnsoftware.mako;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.boot.task.SimpleAsyncTaskExecutorCustomizer;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

public final class Laufende implements SimpleAsyncTaskExecutorCustomizer {

  private final AtomicInteger anzahl = new AtomicInteger();

  @Override
  public void customize(SimpleAsyncTaskExecutor executor) {
    executor.setTaskDecorator(aufgabe -> {
      anzahl.incrementAndGet();
      return () -> {
        try {
          aufgabe.run();
        } finally {
          anzahl.decrementAndGet();
        }
      };
    });
  }

  void abwarten(Duration hoechstens) {
    var bis = Instant.now().plus(hoechstens);
    while (anzahl.get() > 0 && Instant.now().isBefore(bis)) {
      try {
        Thread.sleep(20);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return;
      }
    }
  }
}
