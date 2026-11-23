package de.dmnsoftware.mako.pruefung.internal.domain.pruefen;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.syntax.Trennzeichen;
import de.dmnsoftware.edifact.testdaten.Eingangsnachrichten;
import de.dmnsoftware.edifact.testdaten.Rohnachricht;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.mako.pruefung.internal.adapter.regeln.YamlRegelwerkLader;
import de.dmnsoftware.mako.pruefung.internal.domain.version.Formatversion;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.List;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

final class Pruefumgebung {

  static final Formatversion VERSION =
      new YamlRegelwerkLader(new PathMatchingResourcePatternResolver())
          .lade(List.of("classpath*:regeln/"))
          .versionen()
          .getFirst();
  static final Instant JETZT = Instant.parse("2026-10-05T09:15:00Z");
  static final MarktpartnerId WIR = new MarktpartnerId("9900000000011", Vergabestelle.BDEW);
  static final MarktpartnerId PARTNER = new MarktpartnerId("9900000000029", Vergabestelle.BDEW);

  private Pruefumgebung() {}

  record Gepruefte(Nachrichtenrohling rohling, Syntaxergebnis syntax, Ahbergebnis ahb) {}

  static Gepruefte pruefe(Nachrichtenrohling rohling) {
    var syntax = new Syntaxpruefer(VERSION).pruefe(rohling);
    var ahb =
        new AhbPruefer(VERSION, rohling.unb(), JETZT, Trennzeichen.STANDARD)
            .pruefe(rohling.kopf().kennung().typ(), syntax);
    return new Gepruefte(rohling, syntax, ahb);
  }

  static Rohnachricht gueltig(int pid, long saat) {
    return new Eingangsnachrichten(new Testkennungen(saat), JETZT).gueltig(pid, PARTNER, WIR);
  }

  static Nachrichtenrohling rohling(Rohnachricht nachricht, long saat) {
    return rohling(
        new Testinterchange(new Testkennungen(saat), JETZT).bytes(PARTNER, WIR, nachricht));
  }

  static Nachrichtenrohling rohling(byte[] interchange) {
    return rohling(new ByteArrayInputStream(interchange));
  }

  static Nachrichtenrohling minimalnachricht(int pid) {
    return rohling(
        Pruefumgebung.class.getResourceAsStream("/pruefung/nachrichten/" + pid + ".edi"));
  }

  private static Nachrichtenrohling rohling(InputStream eingabe) {
    try (eingabe;
        var leser = new InterchangeLeser(eingabe)) {
      return new Nachrichtensammler(leser).next();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
