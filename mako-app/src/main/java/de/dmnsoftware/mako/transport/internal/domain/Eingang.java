package de.dmnsoftware.mako.transport.internal.domain;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

public record Eingang(
    UUID id, String mandant, String quelle, Instant empfangenUm, long groesse, String sha256) {

  public static Eingang aus(String mandant, String quelle, Instant empfangenUm, byte[] inhalt) {
    return new Eingang(
        UUID.randomUUID(), mandant, quelle, empfangenUm, inhalt.length, sha256(inhalt));
  }

  public static Eingang zuGross(String mandant, String quelle, Instant empfangenUm, long groesse) {
    return new Eingang(UUID.randomUUID(), mandant, quelle, empfangenUm, groesse, null);
  }

  private static String sha256(byte[] inhalt) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(inhalt));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
