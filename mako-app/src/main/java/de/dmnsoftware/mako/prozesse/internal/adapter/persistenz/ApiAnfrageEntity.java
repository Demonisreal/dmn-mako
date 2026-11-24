package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

@Entity
@Table(name = "api_anfrage", schema = "prozesse")
class ApiAnfrageEntity {

  @Id private String schluessel;

  @TenantId
  @Column(name = "mandant_id")
  private String mandant;

  @Column(name = "inhalt_sha256")
  private String fingerabdruck;

  @Column(name = "vorgang_id")
  private UUID vorgang;

  @Column(name = "angelegt_um")
  private Instant angelegtUm;

  protected ApiAnfrageEntity() {}

  ApiAnfrageEntity(String schluessel, String fingerabdruck, UUID vorgang, Instant angelegtUm) {
    this.schluessel = schluessel;
    this.fingerabdruck = fingerabdruck;
    this.vorgang = vorgang;
    this.angelegtUm = angelegtUm;
  }

  String fingerabdruck() {
    return fingerabdruck;
  }

  UUID vorgang() {
    return vorgang;
  }
}
