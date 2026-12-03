package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

@Entity
@Table(name = "eingang_verarbeitet", schema = "prozesse")
class EingangVerarbeitetEntity {

  @Embeddable
  record Schluessel(@Column(name = "nachricht_id") UUID nachricht, String vorgangsnummer) {}

  @EmbeddedId private Schluessel schluessel;

  @TenantId
  @Column(name = "mandant_id")
  private String mandant;

  @Column(name = "verarbeitet_um")
  private Instant verarbeitetUm;

  protected EingangVerarbeitetEntity() {}

  EingangVerarbeitetEntity(Schluessel schluessel, Instant verarbeitetUm) {
    this.schluessel = schluessel;
    this.verarbeitetUm = verarbeitetUm;
  }
}
