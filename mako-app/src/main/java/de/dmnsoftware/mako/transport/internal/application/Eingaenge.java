package de.dmnsoftware.mako.transport.internal.application;

import de.dmnsoftware.mako.transport.internal.domain.Eingang;

public interface Eingaenge {

  boolean anlegen(Eingang eingang, byte[] inhalt);

  void zuGrossAnlegen(Eingang eingang);
}
