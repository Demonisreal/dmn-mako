package de.dmnsoftware.mako;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

public final class Testtokens {

  private Testtokens() {}

  public static String fuer(String issuer, String mandant, String rolle) {
    var jetzt = Instant.now();
    var claims =
        new JWTClaimsSet.Builder()
            .issuer(issuer)
            .audience("mako-app")
            .subject(rolle)
            .issueTime(Date.from(jetzt))
            .expirationTime(Date.from(jetzt.plusSeconds(300)))
            .claim("realm_access", Map.of("roles", List.of(rolle)))
            .claim("mandant", mandant)
            .build();
    var schluessel = TestUmgebung.testschluessel();
    var jwt =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(schluessel.getKeyID()).build(), claims);
    try {
      jwt.sign(new RSASSASigner(schluessel));
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
    return jwt.serialize();
  }
}
