package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import de.dmnsoftware.mako.prozesse.internal.application.Belieferung;
import de.dmnsoftware.mako.prozesse.internal.application.Belieferungen;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class JpaBelieferungen implements Belieferungen {

  private static final String STORNIERT = "STORNIERT";

  private final BelieferungRepository belieferungen;

  JpaBelieferungen(BelieferungRepository belieferungen) {
    this.belieferungen = belieferungen;
  }

  @Override
  public Optional<Belieferung> am(UUID marktlokation, LocalDate tag) {
    return belieferungen.findByMarktlokationAndStatusNot(marktlokation, STORNIERT).stream()
        .filter(belieferung -> enthaelt(belieferung, tag))
        .findFirst()
        .map(JpaBelieferungen::belieferung);
  }

  @Override
  public boolean ueberschneidet(UUID marktlokation, LocalDate beginn) {
    return belieferungen.findByMarktlokationAndStatusNot(marktlokation, STORNIERT).stream()
        .anyMatch(belieferung -> belieferung.ende() == null || belieferung.ende().isAfter(beginn));
  }

  @Override
  public void anlegen(
      UUID marktlokation,
      String kundennummer,
      LocalDate beginn,
      Optional<LocalDate> vertragsbindungBis) {
    belieferungen.save(
        new BelieferungEntity(
            UUID.randomUUID(),
            marktlokation,
            kundennummer,
            beginn,
            vertragsbindungBis.orElse(null)));
  }

  @Override
  public void beenden(UUID marktlokation, LocalDate ende) {
    belieferungen.findByMarktlokationAndStatusNot(marktlokation, STORNIERT).stream()
        .filter(belieferung -> belieferung.beginn().isBefore(ende))
        .filter(belieferung -> belieferung.ende() == null || belieferung.ende().isAfter(ende))
        .forEach(belieferung -> {
          belieferung.beenden(ende);
          belieferungen.save(belieferung);
        });
  }

  private static boolean enthaelt(BelieferungEntity belieferung, LocalDate tag) {
    return !belieferung.beginn().isAfter(tag)
        && (belieferung.ende() == null || belieferung.ende().isAfter(tag));
  }

  private static Belieferung belieferung(BelieferungEntity belieferung) {
    return new Belieferung(
        belieferung.id(),
        belieferung.marktlokation(),
        belieferung.kundennummer(),
        belieferung.beginn(),
        Optional.ofNullable(belieferung.ende()),
        Optional.ofNullable(belieferung.vertragsbindungBis()));
  }
}
