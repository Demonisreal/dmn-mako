# 0009 Transport hinter einem Port, Dateisystem statt AS4

- Status: angenommen
- Datum: 2026-11-24

## Kontext und Problem

Marktpartner tauschen EDIFACT-Dateien in der Sparte Strom über AS4 aus. Ein AS4-Endpunkt braucht Zertifikate aus der Marktpartner-PKI, eine Registrierung bei den Partnern und einen Betrieb, der für ein Portfolio-System nicht verfügbar ist. Trotzdem muss das System Dateien empfangen und senden, und alle Fristen hängen am Übertragungszeitpunkt (ÜZ, GPKE-1 Kap. 7).

Dazu kommt ein Sicherheitsbefund aus der AHB-Prüfung: Der UNB-Absender einer Datei ist nicht an den Weg gebunden, auf dem sie ankommt. Eine gefälschte Datei mit fremder Absender-ID und passender Referenz kann die Absenderreferenz des echten Partners belegen. Dessen echte Datei bekäme danach eine CONTRL mit UCI 26 (Dublette).

## Entscheidungstreiber

- Der fachliche Kern darf nicht wissen, wie eine Datei ankommt.
- Ein späterer AS4-Anschluss soll ohne Änderung an `edifact`, `pruefung` und `prozesse` möglich sein.
- Der ÜZ muss eindeutig definiert sein, weil alle Fristen daran hängen.
- Eine Datei darf nur dann eine Antwort auslösen oder eine Referenz belegen, wenn ihr Absender zum Eingangsweg gehört.
- Mehrere Instanzen dürfen dasselbe Verzeichnis abholen, ohne dass eine Datei doppelt verarbeitet wird.

## Entscheidung

### Port und Adapter

`transport` kapselt den Austausch hinter dem Port `Austausch` (`abholen`, `erledigt`, `abgewiesen`, `ablegen`). Umgesetzt ist er als `DateisystemAustausch`. Ein AS4-Adapter oder ein SFTP-Adapter setzt denselben Port um. Gebaut wird keiner von beiden.

Der übliche Weg in der Praxis ist ein externes AS4-Gateway, das empfangene Dateien in Verzeichnisse legt und abgelegte Dateien versendet. Für diesen Betrieb reicht genau der Dateisystem-Adapter.

### Kanäle

Ein Kanal ist ein Verzeichnis je Partner oder Partnergruppe unter `mako.transport.verzeichnis`, mit den Unterordnern `eingang`, `ausgang`, `erledigt` und `abgewiesen`. Jeder Kanal gehört zu genau einem Mandanten und nennt die MP-IDs, die als UNB-Absender (DE0004) zulässig sind:

```yaml
mako:
  transport:
    verzeichnis: /var/lib/mako/austausch
    takt: 2s
    abholung: 20
    budget-je-takt: 64MB
    kanaele:
      - name: netzbetreiber
        mandant: "9900000000011"
        absender: ["9900000000029"]
```

### Absenderbindung

- `transport` gibt den Kanal mit `DateiEmpfangen` weiter.
- `edifact` prüft nach dem Lesen des UNB, ob der Absender in `kanal.absender` steht. Das passiert **vor** dem Anlegen des Interchange mit Absenderreferenz.
- Ist der Absender fremd, entsteht nur ein Interchange ohne Kopf im Status `ABGEBROCHEN` mit dem Grund `ABSENDER_NICHT_IM_KANAL`. `pruefung` macht daraus einen Klärfall mit hoher Priorität. Es gibt keine CONTRL und keine APERAK, und die Referenz des echten Absenders bleibt frei.
- Das gilt auch für eine unlesbare Datei, deren UNB-Absender noch lesbar ist. Sonst ginge eine CONTRL an einen Partner, der die Datei nie geschickt hat.
- Dateien, die nicht über einen Kanal kommen (interne Aufrufer von `DateiAnnehmen`, Tests), haben keinen Kanal und werden nicht gebunden. Einen solchen Weg nach außen gibt es nicht.

### Abholen

- Ein Takt (`mako.transport.takt`, Vorgabe 2 s) fragt die Eingangsverzeichnisse ab, höchstens `abholung` Dateien je Kanal und Takt. Beim Auflisten hält der Adapter nur die `abholung` kleinsten Namen (Heap über `newDirectoryStream`), nicht alle Einträge. Viele leere Dateien füllen so nicht den Speicher. Jeder Eintrag kostet aber weiter einen `stat`, damit Ordner und Verweise mit kleinen Namen die Plätze nicht dauerhaft belegen. Für den Betrieb gehört deshalb eine Dateizahl-Quote je Partnerzugang dazu. Ein `WatchService` ist auf Bind-Mounts und Netzlaufwerken unzuverlässig. Abfragen ist einfach und testbar.
- Abgeholt werden nur reguläre Dateien, Symlinks werden nicht verfolgt. Dateien mit Endung `.tmp` und versteckte Dateien bleiben liegen, sie sind noch nicht fertig geschrieben.
- Auch die Ordner selbst dürfen keine Verweise sein. Vor jedem Zugriff vergleicht der Adapter den aufgelösten Pfad von `<kanal>/<ordner>` mit dem erwarteten unter `mako.transport.verzeichnis`. Weicht er ab, weil der Kanal oder einer seiner Ordner ein Symlink ist, bricht der Zugriff mit einem Fehler ab. Sonst könnte ein Partner seinen Eingang auf den eines anderen Kanals zeigen lassen und dessen Dateien als eigene einliefern.
- Die Größe wird vor dem Lesen geprüft, gelesen werden höchstens Grenze + 1 Byte. Ist die Datei zu groß, landet sie in `abgewiesen`. Der Eingang steht dann ohne Inhalt im Status `ZU_GROSS`, und es entsteht ein Klärfall `DATEI_ZU_GROSS`.
- Dateien werden einzeln gelesen, angenommen und verschoben. Im Speicher liegt also höchstens eine Datei. Über alle Kanäle gilt je Takt ein Byte-Budget (`mako.transport.budget-je-takt`, Vorgabe 64 MB, das Doppelte der Höchstgröße). Passt die nächste Datei nicht mehr hinein, bleibt sie bis zum nächsten Takt liegen. Die erste Datei eines Takts wird immer gelesen, so kommt auch eine Datei an der Höchstgröße voran. Mit welchem Kanal ein Takt beginnt, wechselt reihum. Ein Partner mit großem Rückstand kann die übrigen Kanäle so nicht dauerhaft aushungern.
- Scheitert ein Kanal, etwa an einem Ordner, der ein Symlink ist, schreibt die Abholung einen Fehler ins Log und macht mit dem nächsten Kanal weiter.
- Danach folgt die Annahme über die SHA-256 je Mandant, wie bisher. Die Datei wird nach `erledigt` verschoben.
- Holen zwei Instanzen dieselbe Datei, nimmt die Annahme sie einmal an, die zweite meldet „doppelt“. Ist die Datei beim Verschieben schon weg, wird das still übergangen.
- Der Dateiname kommt nie in einen Pfad der Anwendung. Er wird gekürzt und ohne Sonderzeichen als `quelle` gespeichert.

### Ablegen

- Für jede ausgehende Datei sucht `transport` den Kanal des Mandanten, dessen Absenderliste den Empfänger enthält.
- Geschrieben wird nach `ausgang/<name>.tmp`, mit `fsync`, danach folgt ein `ATOMIC_MOVE` auf den Namen nach AF Kap. 2.12. Ein schon vorhandener Entwurf wird vorher gelöscht und neu exklusiv angelegt (`CREATE_NEW`). Ein Symlink unter dem Namen des Entwurfs lenkt das Schreiben so nicht auf eine fremde Datei um.
- Erst danach wird der Ausgang `VERSENDET` und `DateiVersendet` veröffentlicht. `edifact` meldet daraufhin `NachrichtVersendet` mit Datenaustauschreferenz.
- Stürzt die Anwendung dazwischen ab, wird die Datei erneut abgelegt (at least once). Der Empfänger erkennt eine Wiederholung an der SHA-256 bzw. an der Datenaustauschreferenz.
- Ohne passenden Kanal bleibt der Ausgang `BEREIT` und es gibt ein WARN-Log. Die Frist des Vorgangs läuft weiter und meldet den hängenden Versand.

### Übertragungszeitpunkt

Beim Dateisystem ist der ÜZ der Zeitpunkt des Ablegens bzw. Abholens nach der `Clock` der Anwendung. Bei AS4 wäre es der Zeitpunkt der Zustellquittung (Receipt). Ein AS4-Adapter muss `DateiVersendet` deshalb erst mit der Quittung melden.

## Verworfene Alternativen

- **AS4 selbst umsetzen:** Zertifikate, Partnerregistrierung und Betrieb stehen nicht zur Verfügung, und das Ergebnis wäre nicht vorführbar.
- **SFTP-Adapter:** In der Sparte Strom kein zulässiger Weg für die Marktkommunikation. Er wäre nur ein weiterer Adapter am selben Port.
- **Absenderprüfung in `pruefung`:** Dort ist der Interchange samt Absenderreferenz schon angelegt. Die gefälschte Datei hätte die Referenz dann schon belegt.
- **`WatchService`:** unzuverlässig auf Bind-Mounts und Volumes, schwer zu testen.

## Folgen

- **Gut:**
  - Der Kern kennt keinen Transport.
  - Ein AS4-Gateway lässt sich ohne Code anschließen, ein eigener AS4-Adapter nur in `transport`.
  - Eine gefälschte Datei verbraucht keine Referenz und löst keine Antwort aus.
- **Schlecht:**
  - Die Kanalbindung ist nur so gut wie die Rechte auf die Verzeichnisse. Wer in ein Eingangsverzeichnis schreiben darf, kann Dateien mit den dort erlaubten Absendern einliefern.
  - Partnerzugänge zum Austauschverzeichnis dürfen keine Symlinks und Hardlinks anlegen, bei OpenSSH etwa `internal-sftp -P symlink,hardlink`. Gegen Hardlinks auf fremde Dateien schützt der Adapter nicht.
  - Bei AS4 käme die Bindung aus dem Zertifikat des Absenders. Hier ersetzt sie die Zuordnung Verzeichnis zu Partner.
  - Der Takt verzögert den Eingang um bis zu `mako.transport.takt`. Für Fristen im Minutenbereich (CONTRL 15 min) ist das vernachlässigbar.
  - Dateien einer Abholung werden nebeneinander verarbeitet, ohne feste Reihenfolge. Die Vorgänge müssen deshalb jede Reihenfolge ihrer Eingänge aushalten. Wie das Lieferende damit umgeht, steht in [ADR 0015](0015-lieferende-widerspruch-und-lesarten.md).
