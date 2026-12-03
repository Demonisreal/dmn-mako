package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

@Entity
@Table(name = "frist", schema = "prozesse")
class FristEntity {

  @Id private UUID id;

  @TenantId
  @Column(name = "mandant_id")
  private String mandant;

  @Column(name = "vorgang_id")
  private UUID vorgang;

  private int schrittnummer;

  private String art;

  @Column(name = "faellig_um")
  private Instant faelligUm;

  @Column(name = "erinnern_um")
  private Instant erinnernUm;

  private String status;

  @Column(name = "fehlendes_jahr")
  private Integer fehlendesJahr;

  private int fehlversuche;

  @Column(name = "naechster_versuch_um")
  private Instant naechsterVersuchUm;

  @Version private long version;

  protected FristEntity() {}

  FristEntity(UUID id, UUID vorgang, String art) {
    this.id = id;
    this.vorgang = vorgang;
    this.art = art;
  }

  void termin(int schrittnummer, Instant faelligUm, Instant erinnernUm) {
    this.schrittnummer = schrittnummer;
    this.faelligUm = faelligUm;
    this.erinnernUm = erinnernUm;
    this.fehlendesJahr = null;
    this.status = "OFFEN";
    this.fehlversuche = 0;
    this.naechsterVersuchUm = null;
  }

  void nichtBerechenbar(int schrittnummer, int jahr) {
    this.schrittnummer = schrittnummer;
    this.faelligUm = null;
    this.erinnernUm = null;
    this.fehlendesJahr = jahr;
    this.status = "NICHT_BERECHENBAR";
    this.fehlversuche = 0;
    this.naechsterVersuchUm = null;
  }

  void zurueckstellen(int fehlversuche, Instant naechsterVersuchUm) {
    this.fehlversuche = fehlversuche;
    this.naechsterVersuchUm = naechsterVersuchUm;
  }

  void status(String status) {
    this.status = status;
  }

  UUID id() {
    return id;
  }

  UUID vorgang() {
    return vorgang;
  }

  String art() {
    return art;
  }

  Instant faelligUm() {
    return faelligUm;
  }

  Instant erinnernUm() {
    return erinnernUm;
  }

  String status() {
    return status;
  }
}
