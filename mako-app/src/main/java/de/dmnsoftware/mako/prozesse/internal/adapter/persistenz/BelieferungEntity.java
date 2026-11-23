package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

@Entity
@Table(name = "belieferung", schema = "prozesse")
class BelieferungEntity {

  @Id private UUID id;

  @TenantId
  @Column(name = "mandant_id")
  private String mandant;

  @Column(name = "marktlokation_id")
  private UUID marktlokation;

  private String kundennummer;

  private LocalDate beginn;

  private LocalDate ende;

  @Column(name = "vertragsbindung_bis")
  private LocalDate vertragsbindungBis;

  private String status;

  @Version private long version;

  protected BelieferungEntity() {}

  BelieferungEntity(
      UUID id,
      UUID marktlokation,
      String kundennummer,
      LocalDate beginn,
      LocalDate vertragsbindungBis) {
    this.id = id;
    this.marktlokation = marktlokation;
    this.kundennummer = kundennummer;
    this.beginn = beginn;
    this.vertragsbindungBis = vertragsbindungBis;
    this.status = "GEPLANT";
  }

  void beenden(LocalDate ende) {
    this.ende = ende;
    this.status = "BEENDET";
  }

  UUID id() {
    return id;
  }

  UUID marktlokation() {
    return marktlokation;
  }

  String kundennummer() {
    return kundennummer;
  }

  LocalDate beginn() {
    return beginn;
  }

  LocalDate ende() {
    return ende;
  }

  LocalDate vertragsbindungBis() {
    return vertragsbindungBis;
  }

  String status() {
    return status;
  }
}
