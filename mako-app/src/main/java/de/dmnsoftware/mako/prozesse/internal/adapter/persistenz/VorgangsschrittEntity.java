package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

@Entity
@Immutable
@Table(name = "vorgang_schritt", schema = "prozesse")
class VorgangsschrittEntity {

  @Id private UUID id;

  @TenantId
  @Column(name = "mandant_id")
  private String mandant;

  @Column(name = "vorgang_id")
  private UUID vorgang;

  private int nummer;

  private String ereignis;

  @Column(name = "von_status")
  private String vonStatus;

  @Column(name = "nach_status")
  private String nachStatus;

  private String ergebnis;

  @Column(name = "nachricht_id")
  private UUID nachricht;

  @JdbcTypeCode(SqlTypes.JSON)
  private Map<String, String> details;

  private Instant zeitpunkt;

  protected VorgangsschrittEntity() {}

  VorgangsschrittEntity(
      UUID id,
      UUID vorgang,
      int nummer,
      String ereignis,
      String vonStatus,
      String nachStatus,
      String ergebnis,
      UUID nachricht,
      Map<String, String> details,
      Instant zeitpunkt) {
    this.id = id;
    this.vorgang = vorgang;
    this.nummer = nummer;
    this.ereignis = ereignis;
    this.vonStatus = vonStatus;
    this.nachStatus = nachStatus;
    this.ergebnis = ergebnis;
    this.nachricht = nachricht;
    this.details = details;
    this.zeitpunkt = zeitpunkt;
  }

  UUID vorgang() {
    return vorgang;
  }

  int nummer() {
    return nummer;
  }

  String ereignis() {
    return ereignis;
  }

  String nachStatus() {
    return nachStatus;
  }

  Map<String, String> details() {
    return details;
  }

  String ergebnis() {
    return ergebnis;
  }
}
