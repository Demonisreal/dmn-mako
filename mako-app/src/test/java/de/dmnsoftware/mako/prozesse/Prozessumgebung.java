package de.dmnsoftware.mako.prozesse;

import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.kennung.MaloId;
import de.dmnsoftware.edifact.kennung.MarktpartnerId;
import de.dmnsoftware.edifact.kennung.Vergabestelle;
import de.dmnsoftware.edifact.testdaten.Rohnachricht;
import de.dmnsoftware.edifact.testdaten.Testinterchange;
import de.dmnsoftware.edifact.testdaten.Testkennungen;
import de.dmnsoftware.edifact.testdaten.Testnachrichten;
import de.dmnsoftware.mako.prozesse.internal.application.Anmeldung;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Kundenart;
import de.dmnsoftware.mako.prozesse.internal.domain.lieferbeginn.Wechselgrund;
import de.dmnsoftware.mako.pruefung.api.NachrichtGeprueft;
import de.dmnsoftware.mako.pruefung.api.VerarbeitbarerGeschaeftsvorfall;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public final class Prozessumgebung {

  public static final String MANDANT = "9900000000011";
  public static final String ANDERER_MANDANT = "9900000000037";
  public static final MarktpartnerId WIR = new MarktpartnerId(MANDANT, Vergabestelle.BDEW);
  public static final MarktpartnerId NETZ = new MarktpartnerId("9900000000029", Vergabestelle.BDEW);
  public static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

  public static final Map<UUID, Nachrichtenrohling> ROHLINGE = new ConcurrentHashMap<>();

  private Prozessumgebung() {}

  public static MaloId neueMalo() {
    return new Testkennungen(ThreadLocalRandom.current().nextLong()).malo();
  }

  public static Anmeldung anmeldung(MaloId malo, LocalDate beginn) {
    return new Anmeldung(
        malo.id(),
        NETZ.id(),
        beginn,
        Wechselgrund.WECHSEL,
        Kundenart.HAUSHALT,
        "K" + ThreadLocalRandom.current().nextInt(1_000_000),
        Testnachrichten.KUNDE,
        Testnachrichten.ANSCHRIFT,
        Optional.empty(),
        Testnachrichten.BILANZKREIS);
  }

  public static Instant mitternacht(LocalDate tag) {
    return tag.atStartOfDay(BERLIN).toInstant();
  }

  public static NachrichtGeprueft geprueft(
      String mandant,
      Rohnachricht nachricht,
      MarktpartnerId absender,
      String vorgangsnummer,
      String pid,
      Instant empfangenUm) {
    var bytes =
        new Testinterchange(new Testkennungen(1), empfangenUm.truncatedTo(ChronoUnit.MINUTES))
            .bytes(absender, WIR, nachricht);
    try (var leser = new InterchangeLeser(new ByteArrayInputStream(bytes))) {
      var rohling = new Nachrichtensammler(leser).next();
      var id = UUID.randomUUID();
      ROHLINGE.put(id, rohling);
      return new NachrichtGeprueft(
          UUID.randomUUID(),
          id,
          UUID.randomUUID(),
          mandant,
          rohling.kopf().kennung().typ(),
          LocalDate.of(2026, 10, 1),
          empfangenUm,
          List.of(new VerarbeitbarerGeschaeftsvorfall(1, Optional.of(vorgangsnummer), pid)));
    }
  }
}
