package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

@Entity
@Table(name = "vorgang_referenz", schema = "prozesse")
class VorgangsreferenzEntity {

  @Embeddable
  record Schluessel(String art, String partner, String wert) {}

  @EmbeddedId private Schluessel schluessel;

  @TenantId
  @Column(name = "mandant_id")
  private String mandant;

  @Column(name = "vorgang_id")
  private UUID vorgang;

  protected VorgangsreferenzEntity() {}

  VorgangsreferenzEntity(Schluessel schluessel, UUID vorgang) {
    this.schluessel = schluessel;
    this.vorgang = vorgang;
  }

  UUID vorgang() {
    return vorgang;
  }
}
