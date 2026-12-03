package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "marktlokation", schema = "prozesse")
class MarktlokationEntity {

  @Id private UUID id;

  @TenantId
  @Column(name = "mandant_id")
  private String mandant;

  @Column(name = "malo_id")
  private String malo;

  private String netzbetreiber;

  private String messstellenbetreiber;

  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(name = "melo_ids")
  private List<String> melos = new ArrayList<>();

  private String messtechnik;

  @Version private long version;

  protected MarktlokationEntity() {}

  MarktlokationEntity(UUID id, String malo, String netzbetreiber, String messtechnik) {
    this.id = id;
    this.malo = malo;
    this.netzbetreiber = netzbetreiber;
    this.messtechnik = messtechnik;
  }

  UUID id() {
    return id;
  }

  String mandant() {
    return mandant;
  }

  String malo() {
    return malo;
  }

  String netzbetreiber() {
    return netzbetreiber;
  }

  String messtechnik() {
    return messtechnik;
  }

  List<String> melos() {
    return List.copyOf(melos);
  }

  void meloMerken(String melo) {
    if (!melos.contains(melo)) {
      melos.add(melo);
    }
  }
}
