package archfixtures.beispiel.internal.domain;

public class DomainMitSystemzeit {

  long millis() {
    return System.currentTimeMillis();
  }

  long nanos() {
    return System.nanoTime();
  }
}
