package de.dmnsoftware.mako.edifact.internal.domain;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

import de.dmnsoftware.edifact.interchange.Ereignis;
import de.dmnsoftware.edifact.interchange.InterchangeLeser;
import de.dmnsoftware.edifact.interchange.Nachrichtenkopf;
import de.dmnsoftware.edifact.interchange.Nachrichtenrohling;
import de.dmnsoftware.edifact.interchange.Nachrichtensammler;
import de.dmnsoftware.edifact.syntax.Datenelement;
import de.dmnsoftware.edifact.syntax.EdifactLesefehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Ebene;
import de.dmnsoftware.edifact.syntax.EdifactSyntaxFehler.Grund;
import de.dmnsoftware.edifact.syntax.LeseGrenzen;
import de.dmnsoftware.edifact.syntax.Segment;
import de.dmnsoftware.edifact.syntax.SegmentLeser;
import de.dmnsoftware.mako.edifact.api.Abbruchgrund;
import de.dmnsoftware.mako.edifact.api.GelesenerGeschaeftsvorfall;
import de.dmnsoftware.mako.edifact.api.Syntaxbefund;
import de.dmnsoftware.mako.edifact.api.Unb;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

public final class Eingangsleser {

  private static final Pattern MP_ID = Pattern.compile("[0-9]{13}");
  private static final int REFERENZ_LAENGE = 14;

  private Eingangsleser() {}

  public static Einlesung lesen(
      byte[] inhalt, Set<String> eigeneMarktpartner, LeseGrenzen grenzen) {
    InterchangeLeser leser;
    try {
      leser = new InterchangeLeser(new ByteArrayInputStream(inhalt), grenzen);
    } catch (EdifactSyntaxFehler fehler) {
      return new Einlesung.Unlesbar(unbAus(fehler), befund(fehler), typ(fehler));
    } catch (EdifactLesefehler fehler) {
      return new Einlesung.Abgebrochen(Abbruchgrund.LESEN_FEHLGESCHLAGEN);
    }
    try (leser) {
      var unb = new Unb.Gelesen(leser.kopf(), leser.unb().segment());
      if (!eigeneMarktpartner.contains(leser.kopf().empfaenger().id())) {
        return new Einlesung.Unlesbar(
            unb,
            new Syntaxbefund(
                Grund.EMPFAENGER_FALSCH,
                Ebene.UCI,
                leser.unb().fundstelle().segmentnummer(),
                "UNB",
                4,
                1,
                Optional.empty()),
            ersterTyp(leser));
      }
      var lesung = new Lesung(inhalt, leser);
      try {
        return lesung.nachrichten();
      } catch (EdifactSyntaxFehler fehler) {
        return new Einlesung.Unlesbar(unb, befund(fehler), lesung.ersterTyp.or(() -> typ(fehler)));
      }
    } catch (EdifactLesefehler fehler) {
      return new Einlesung.Abgebrochen(Abbruchgrund.LESEN_FEHLGESCHLAGEN);
    }
  }

  public static Nachrichtenrohling rohling(byte[] kopfdaten, String referenz, byte[] rohdaten) {
    try (var kopf = new SegmentLeser(new ByteArrayInputStream(kopfdaten))) {
      var unz =
          new Segment("UNZ", Datenelement.of("1"), Datenelement.of(referenz))
              .alsText(kopf.trennzeichen())
              .getBytes(ISO_8859_1);
      var datei =
          new SequenceInputStream(
              Collections.enumeration(
                  List.<InputStream>of(
                      new ByteArrayInputStream(kopfdaten),
                      new ByteArrayInputStream(rohdaten),
                      new ByteArrayInputStream(unz))));
      try (var leser = new InterchangeLeser(datei)) {
        return new Nachrichtensammler(leser).next();
      }
    }
  }

  private static Optional<String> ersterTyp(InterchangeLeser leser) {
    try {
      while (leser.hasNext()) {
        if (leser.next() instanceof Ereignis.NachrichtBeginn(var kopf, var _)) {
          return Optional.of(kopf.kennung().typ());
        }
      }
      return Optional.empty();
    } catch (EdifactSyntaxFehler fehler) {
      return typ(fehler);
    }
  }

  private static Optional<String> typ(EdifactSyntaxFehler fehler) {
    return fehler
        .nachrichtenkennung()
        .map(kennung -> kennung.komponente(0))
        .filter(typ -> !typ.isEmpty());
  }

  private static final class Lesung {

    private final byte[] inhalt;
    private final InterchangeLeser leser;
    private Optional<String> ersterTyp = Optional.empty();

    Lesung(byte[] inhalt, InterchangeLeser leser) {
      this.inhalt = inhalt;
      this.leser = leser;
    }

    Einlesung nachrichten() {
      var nachrichten = new ArrayList<Nachrichtenausschnitt>();
      byte[] kopfdaten = null;
      Ausschnitt laufend = null;
      while (leser.hasNext()) {
        switch (leser.next()) {
          case Ereignis.NachrichtBeginn(var kopf, var unh) -> {
            int beginn = Math.toIntExact(unh.fundstelle().byteOffset());
            if (kopfdaten == null) {
              kopfdaten = Arrays.copyOf(inhalt, beginn);
              ersterTyp = Optional.of(kopf.kennung().typ());
            }
            laufend = new Ausschnitt(nachrichten.size() + 1, kopf, beginn);
          }
          case Ereignis.Nutzsegment(var segment, var position) -> {
            if (leser.stand().byteOffset() - laufend.beginn
                > Nachrichtensammler.STANDARD_BYTES_JE_NACHRICHT) {
              return new Einlesung.Abgebrochen(Abbruchgrund.NACHRICHT_ZU_GROSS);
            }
            laufend.segment(segment.segment());
          }
          case Ereignis.NachrichtEnde _ ->
              nachrichten.add(laufend.fertig(inhalt, Math.toIntExact(leser.stand().byteOffset())));
          case Ereignis.InterchangeEnde _ -> {}
        }
      }
      return new Einlesung.Gelesen(leser.kopf(), leser.unb().segment(), kopfdaten, nachrichten);
    }
  }

  private static Unb unbAus(EdifactSyntaxFehler fehler) {
    return fehler
        .unb()
        .filter(Eingangsleser::antwortbar)
        .<Unb>map(Unb.Roh::new)
        .orElseGet(() ->
            new Unb.Unbrauchbar(
                fehler.unb().isPresent()
                    ? "UNB ohne verwertbare Angaben in 0004, 0010 oder 0020"
                    : "kein lesbares UNB"));
  }

  private static boolean antwortbar(Segment unb) {
    var referenz = unb.komponente(4, 0);
    return MP_ID.matcher(unb.komponente(1, 0)).matches()
        && MP_ID.matcher(unb.komponente(2, 0)).matches()
        && !referenz.isEmpty()
        && referenz.length() <= REFERENZ_LAENGE;
  }

  private static Syntaxbefund befund(EdifactSyntaxFehler fehler) {
    return new Syntaxbefund(
        fehler.grund(),
        fehler.ebene(),
        fehler.fundstelle().segmentnummer(),
        fehler.tag(),
        fehler.elementposition(),
        fehler.komponentenposition(),
        fehler
            .nachrichtenreferenz()
            .map(referenz ->
                new Syntaxbefund.Nachrichtenbezug(
                    referenz,
                    fehler.nachrichtenkennung().orElseThrow(),
                    fehler.segmentposition())));
  }

  private static final class Ausschnitt {

    private final int position;
    private final Nachrichtenkopf kopf;
    private final int beginn;
    private final boolean utilmd;
    private final List<GelesenerGeschaeftsvorfall.Vorgang> vorgaenge = new ArrayList<>();
    private Optional<String> dokumentennummer = Optional.empty();
    private Optional<String> pruefidentifikator = Optional.empty();

    Ausschnitt(int position, Nachrichtenkopf kopf, int beginn) {
      this.position = position;
      this.kopf = kopf;
      this.beginn = beginn;
      this.utilmd = kopf.kennung().typ().equals("UTILMD");
    }

    void segment(Segment segment) {
      switch (segment.tag()) {
        case "BGM" -> {
          if (dokumentennummer.isEmpty()) {
            dokumentennummer =
                Optional.of(segment.komponente(1, 0)).filter(text -> !text.isEmpty());
          }
        }
        case "IDE" -> {
          if (utilmd && segment.qualifier().equals("24")) {
            vorgaenge.add(
                new GelesenerGeschaeftsvorfall.Vorgang(
                    vorgaenge.size() + 1, segment.komponente(1, 0), Optional.empty()));
          }
        }
        case "RFF" -> {
          if (segment.qualifier().equals("Z13")) {
            pruefidentifikator(segment.komponente(0, 1));
          }
        }
        default -> {}
      }
    }

    private void pruefidentifikator(String wert) {
      if (!utilmd) {
        pruefidentifikator = pruefidentifikator.or(() -> Optional.of(wert));
      } else if (!vorgaenge.isEmpty() && vorgaenge.getLast().pruefidentifikator().isEmpty()) {
        var vorgang = vorgaenge.removeLast();
        vorgaenge.add(
            new GelesenerGeschaeftsvorfall.Vorgang(
                vorgang.position(), vorgang.vorgangsnummer(), Optional.of(wert)));
      }
    }

    Nachrichtenausschnitt fertig(byte[] inhalt, int ende) {
      while (ende > beginn && (inhalt[ende - 1] == '\r' || inhalt[ende - 1] == '\n')) {
        ende--;
      }
      List<GelesenerGeschaeftsvorfall> geschaeftsvorfaelle =
          utilmd
              ? List.copyOf(vorgaenge)
              : List.of(new GelesenerGeschaeftsvorfall.GanzeNachricht(1, pruefidentifikator));
      return new Nachrichtenausschnitt(
          position,
          kopf.kennung(),
          kopf.referenz(),
          dokumentennummer,
          Arrays.copyOfRange(inhalt, beginn, ende),
          geschaeftsvorfaelle);
    }
  }
}
