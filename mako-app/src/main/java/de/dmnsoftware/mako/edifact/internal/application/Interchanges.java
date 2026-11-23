package de.dmnsoftware.mako.edifact.internal.application;

import de.dmnsoftware.edifact.interchange.Interchangekopf;
import de.dmnsoftware.mako.edifact.internal.domain.Interchangestatus;
import de.dmnsoftware.mako.edifact.internal.domain.Nachrichtenausschnitt;
import java.time.Instant;
import java.util.UUID;

public interface Interchanges {

  enum Anlage {
    NEU,
    DUBLETTE,
    VORHANDEN
  }

  Anlage gelesenAnlegen(
      UUID id,
      String mandant,
      UUID eingang,
      Interchangekopf kopf,
      byte[] kopfdaten,
      Instant erfasstUm);

  boolean ohneKopfAnlegen(
      UUID id, String mandant, UUID eingang, Interchangestatus status, Instant erfasstUm);

  void nachrichtAnlegen(
      UUID id, String mandant, UUID interchange, Nachrichtenausschnitt ausschnitt);

  String naechsteDatenaustauschreferenz();

  boolean ausgangAnlegen(
      UUID id,
      String mandant,
      UUID auftrag,
      String absender,
      String empfaenger,
      String referenz,
      Instant erfasstUm);
}
