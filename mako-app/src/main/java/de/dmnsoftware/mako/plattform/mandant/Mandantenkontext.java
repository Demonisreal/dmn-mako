package de.dmnsoftware.mako.plattform.mandant;

import java.util.Optional;
import java.util.function.Supplier;

public final class Mandantenkontext {

  private static final ScopedValue<String> MANDANT = ScopedValue.newInstance();

  private Mandantenkontext() {}

  public static <T> T mit(String mandant, Supplier<T> arbeit) {
    return ScopedValue.where(MANDANT, mandant).call(arbeit::get);
  }

  public static void mit(String mandant, Runnable arbeit) {
    ScopedValue.where(MANDANT, mandant).run(arbeit);
  }

  public static Optional<String> aktueller() {
    return MANDANT.isBound() ? Optional.of(MANDANT.get()) : Optional.empty();
  }

  static <X extends Throwable> void gebunden(String mandant, ScopedValue.CallableOp<Void, X> arbeit)
      throws X {
    ScopedValue.where(MANDANT, mandant).call(arbeit);
  }
}
