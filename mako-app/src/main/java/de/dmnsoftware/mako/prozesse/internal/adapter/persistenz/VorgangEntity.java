package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

@Entity
@Table(name = "vorgang", schema = "prozesse")
class VorgangEntity {

  @Id private UUID id;

  @TenantId
  @Column(name = "mandant_id")
  private String mandant;

  private String art;

  private String status;

  @Column(name = "marktlokation_id")
  private UUID marktlokation;

  private String gegenpartei;

  private LocalDate zuordnungsbeginn;

  private LocalDate zuordnungsende;

  private String vorgangsnummer;

  private int schrittnummer;

  private boolean abgeschlossen;

  private String kundennummer;

  @Column(name = "vertragsbindung_bis")
  private LocalDate vertragsbindungBis;

  @Column(name = "uebertragungstag_anmeldung")
  private LocalDate uebertragungstagAnmeldung;

  @Column(name = "anfrage_eingegangen_um")
  private Instant anfrageEingegangenUm;

  private String messtechnik;

  private String entscheidung;

  @Column(name = "entscheidung_code")
  private String entscheidungCode;

  @Column(name = "antwort_quittiert")
  private boolean antwortQuittiert;

  @Column(name = "angelegt_um")
  private Instant angelegtUm;

  @Column(name = "geaendert_um")
  private Instant geaendertUm;

  @Version private long version;

  protected VorgangEntity() {}

  VorgangEntity(
      UUID id,
      String art,
      UUID marktlokation,
      String gegenpartei,
      LocalDate zuordnungsbeginn,
      String vorgangsnummer,
      String kundennummer,
      LocalDate vertragsbindungBis,
      Instant angelegtUm) {
    this.id = id;
    this.art = art;
    this.marktlokation = marktlokation;
    this.gegenpartei = gegenpartei;
    this.zuordnungsbeginn = zuordnungsbeginn;
    this.vorgangsnummer = vorgangsnummer;
    this.kundennummer = kundennummer;
    this.vertragsbindungBis = vertragsbindungBis;
    this.angelegtUm = angelegtUm;
    this.geaendertUm = angelegtUm;
  }

  void anfrage(
      LocalDate uebertragungstagAnmeldung,
      Instant anfrageEingegangenUm,
      String messtechnik,
      String entscheidung,
      String entscheidungCode) {
    this.uebertragungstagAnmeldung = uebertragungstagAnmeldung;
    this.anfrageEingegangenUm = anfrageEingegangenUm;
    this.messtechnik = messtechnik;
    this.entscheidung = entscheidung;
    this.entscheidungCode = entscheidungCode;
  }

  void stand(
      String status,
      int schrittnummer,
      LocalDate zuordnungsende,
      boolean antwortQuittiert,
      Instant geaendertUm) {
    this.status = status;
    this.schrittnummer = schrittnummer;
    this.zuordnungsende = zuordnungsende;
    this.antwortQuittiert = antwortQuittiert;
    this.geaendertUm = geaendertUm;
  }

  void abgeschlossen(boolean abgeschlossen) {
    this.abgeschlossen = abgeschlossen;
  }

  UUID id() {
    return id;
  }

  String mandant() {
    return mandant;
  }

  String art() {
    return art;
  }

  String status() {
    return status;
  }

  UUID marktlokation() {
    return marktlokation;
  }

  String gegenpartei() {
    return gegenpartei;
  }

  LocalDate zuordnungsbeginn() {
    return zuordnungsbeginn;
  }

  LocalDate zuordnungsende() {
    return zuordnungsende;
  }

  String vorgangsnummer() {
    return vorgangsnummer;
  }

  int schrittnummer() {
    return schrittnummer;
  }

  boolean abgeschlossen() {
    return abgeschlossen;
  }

  String kundennummer() {
    return kundennummer;
  }

  LocalDate vertragsbindungBis() {
    return vertragsbindungBis;
  }

  LocalDate uebertragungstagAnmeldung() {
    return uebertragungstagAnmeldung;
  }

  Instant anfrageEingegangenUm() {
    return anfrageEingegangenUm;
  }

  String messtechnik() {
    return messtechnik;
  }

  String entscheidung() {
    return entscheidung;
  }

  String entscheidungCode() {
    return entscheidungCode;
  }

  boolean antwortQuittiert() {
    return antwortQuittiert;
  }

  Instant geaendertUm() {
    return geaendertUm;
  }

  Instant angelegtUm() {
    return angelegtUm;
  }
}
