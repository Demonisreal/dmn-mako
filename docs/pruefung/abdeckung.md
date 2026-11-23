# Abdeckung der AHB-Prüfung

Regelstand `2026-10-01`. Diese Datei erzeugt `AbdeckungTest` aus `regeln/`; der Test schlägt fehl, wenn sie nicht zum Regelstand passt.

- **Bedingungen:** verschiedene Bedingungsnummern, die die Schablone nutzt, mit aufgelösten Zeitbausteinen und Paketvoraussetzungen.
- **maschinell / extern / nicht prüfbar:** Prüfbarkeit laut `bedingungen.yaml`; Hinweise ([500]–[899]) zählen extra und sind nie Teil einer Voraussetzung.
- **Zeilen mit Bedingung:** Status- und Operandenangaben mit Ausdruck. Vollständig heißt: jede Bedingung der Zeile ist maschinell prüfbar. Teilweise: mindestens eine, aber nicht alle. Nicht: keine.
- Was extern oder nicht prüfbar ist, ergibt nie einen Fehler, sondern steht im Prüfergebnis unter `nicht_geprueft`.

| Typ | PID | Name | Bedingungen | maschinell | extern | nicht prüfbar | Hinweise | Zeilen mit Bedingung | vollständig | teilweise | nicht |
|---|---|---|---|---|---|---|---|---|---|---|---|
| UTILMD | 55001 | Anmeldung verb. MaLo | 33 | 22 | 6 | 4 | 1 | 43 | 33 | 0 | 10 |
| UTILMD | 55002 | Bestätigung Anmeldung verb. MaLo | 34 | 22 | 2 | 2 | 8 | 31 | 24 | 1 | 6 |
| UTILMD | 55003 | Ablehnung Anmeldung verb. MaLo | 20 | 14 | 3 | 0 | 3 | 14 | 11 | 0 | 3 |
| UTILMD | 55004 | Abmeldung | 17 | 14 | 0 | 0 | 3 | 20 | 20 | 0 | 0 |
| UTILMD | 55005 | Bestätigung Abmeldung | 12 | 9 | 1 | 0 | 2 | 8 | 7 | 0 | 1 |
| UTILMD | 55006 | Ablehnung Abmeldung | 6 | 4 | 1 | 0 | 1 | 5 | 4 | 0 | 1 |
| UTILMD | 55007 | Abmeldung / Beendigung der Zuordnung | 16 | 14 | 0 | 0 | 2 | 13 | 13 | 0 | 0 |
| UTILMD | 55008 | Bestätigung Abmeldung | 9 | 8 | 1 | 0 | 0 | 6 | 5 | 0 | 1 |
| UTILMD | 55009 | Ablehnung Abmeldung | 6 | 5 | 1 | 0 | 0 | 4 | 3 | 0 | 1 |
| UTILMD | 55010 | Anfrage zur Beendigung der Zuordnung | 16 | 14 | 0 | 0 | 2 | 11 | 11 | 0 | 0 |
| UTILMD | 55011 | Bestätigung Beendigung der Zuordnung | 8 | 7 | 1 | 0 | 0 | 4 | 3 | 0 | 1 |
| UTILMD | 55012 | Ablehnung Beendigung der Zuordnung | 4 | 3 | 1 | 0 | 0 | 3 | 2 | 0 | 1 |
| UTILMD | 55016 | Kündigung | 13 | 13 | 0 | 0 | 0 | 9 | 9 | 0 | 0 |
| UTILMD | 55017 | Bestätigung Kündigung | 16 | 13 | 1 | 0 | 2 | 9 | 8 | 0 | 1 |
| UTILMD | 55018 | Ablehnung Kündigung | 19 | 16 | 1 | 1 | 1 | 11 | 9 | 1 | 1 |
| UTILMD | 55036 | Existierende Zuordnung | 8 | 6 | 0 | 0 | 2 | 6 | 6 | 0 | 0 |
| UTILMD | 55037 | Beendigung der Zuordnung | 10 | 10 | 0 | 0 | 0 | 6 | 6 | 0 | 0 |
| UTILMD | 55038 | Aufhebung einer zukünftigen Zuordnung | 14 | 12 | 0 | 0 | 2 | 12 | 12 | 0 | 0 |
| UTILMD | 55077 | Anmeldung erz. MaLo | 28 | 21 | 6 | 1 | 0 | 24 | 18 | 0 | 6 |
| UTILMD | 55078 | Bestätigung Anmeldung erz. MaLo | 32 | 24 | 1 | 1 | 6 | 27 | 23 | 0 | 4 |
| UTILMD | 55080 | Ablehnung Anmeldung erz. MaLo | 20 | 14 | 3 | 0 | 3 | 16 | 13 | 0 | 3 |
| MSCONS | 13006 | Messwert Storno | 7 | 5 | 0 | 0 | 2 | 6 | 6 | 0 | 0 |
| MSCONS | 13017 | Zählerstand (Strom) | 43 | 24 | 5 | 5 | 9 | 79 | 68 | 4 | 7 |
| MSCONS | 13018 | Lastgang Messlokation, Netzkoppelpunkt | 31 | 13 | 7 | 2 | 9 | 74 | 66 | 2 | 6 |
| MSCONS | 13019 | Energiemenge (Strom) | 54 | 29 | 7 | 3 | 15 | 80 | 70 | 6 | 4 |
| MSCONS | 13025 | Lastgang Marktlokation, Tranche | 30 | 13 | 5 | 2 | 10 | 74 | 66 | 2 | 6 |
