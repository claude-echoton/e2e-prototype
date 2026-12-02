# Fachliche Test-Unterstützung

Ein Tool, das Kunden bei fachlichen Tests hilft: Es führt textuell beschriebene Szenarien gegen eine Kunden-Anwendung aus und erzeugt auf Wunsch Testdaten für manuelle Tests. Die Basis ist projektneutral, Projektspezifisches kommt von außen.

Je Begriff steht der deutsche Fachbegriff (sichtbar für Fachtester und Betreiber) und der englische Code-Name (`_Code_`). Die vollständige Zuordnung der früheren deutschen Namen steht in `docs/naming-map.md`.

## Language

### Test-Inhalt

**Szenario**:
Ein fachlicher Test, beschrieben als Text und umgesetzt als ausführbarer Code.
_Code_: `scenario`
_Avoid_: Testfall, Test, Skript

**Szenariotext**:
Die fachliche Beschreibung eines Szenarios, aus der der Code entsteht.
_Code_: `scenarioText` (Datei unter `texts/`, Hash als `textHash`)
_Avoid_: Spezifikation, Story

**Testpaket**:
Die projektspezifische Sammlung freigegebener Szenarien samt Manifest, die auf der Basis läuft.
_Code_: `testPackage` (Typen und Variablen), `package` (Manifest-Schlüssel, Pfade, REST: `/api/package`)
_Avoid_: Testsuite, Plugin, Projektpaket

**Basis**:
Der projektneutrale, wiederverwendbare Teil des Tools. Er kennt keine Projektspezifika.
_Code_: `basis` (Produktname: Präfix `BASIS_`, `basis.*`, `@basis/runtime`, `com.echoton.basis`)
_Avoid_: Kern, Framework, Plattform

**Smoke-Lauf**:
Ein kleiner Satz Szenarien, die nur lesen oder reversibel sind und prüfen, ob die Umgebung grundsätzlich passt.
_Code_: Tag `smoke`
_Avoid_: Sanity-Check, Vorabtest

### Beteiligte Systeme und Rollen

**App under test (AUT)**:
Das Kundensystem, das getestet wird.
_Code_: `appUnderTest` (Konfiguration: `appUrl`)
_Avoid_: Zielsystem, Testobjekt, SUT

**Instanz**:
Eine laufende Installation der Basis mit Testpaket für genau eine Zielumgebung.
_Code_: `instance`
_Avoid_: Deployment, Mandant

**Persona**:
Ein benannter Testbenutzer mit Rolle in der App under test.
_Code_: `persona` (`role`, `username`, `passwordRef`)
_Avoid_: Testuser, Account, Benutzerprofil

**Fachtester**:
Der Mensch beim Kunden, der Szenarien startet und Ergebnisse prüft.
_Code_: kommt im Code nicht vor (UI-Rolle)
_Avoid_: Anwender, Endnutzer

### Ausführung

**Lauf**:
Eine einzelne Ausführung eines Szenarios mit Lauf-Ausgang.
_Code_: `run` (Status `waiting`, `running`, `passed`, `failed`; Modus `run` oder `undo`)
_Avoid_: Run, Durchlauf, Testlauf

**Lauf-Ausgang**:
Wie ein Lauf geendet hat: bestanden oder fehlgeschlagen, bei Fehlschlag mit Fehlerklasse und Meldung. Nicht zu verwechseln mit den Ergebnissen, die ein Szenario während des Laufs meldet (Lauf-Ereignis `result`).
_Code_: `outcome`
_Avoid_: Lauf-Ergebnis, Resultat

**Daten-Modus**:
Ein Lauf, der nur die Testdaten eines Szenarios anlegt und danach erfolgreich endet.
_Code_: `dataMode` (Env `BASIS_DATA_MODE`, Funktion `dataReady()`)
_Avoid_: Seed-Modus, Setup-Modus

**Lauf-Ereignis**:
Eine einzelne Meldung der Runtime oder des Tools zu einem Lauf (Schritt, Ergebnis, Log-Zeile, Status, Ende, Undo-Ergebnis), in Reihenfolge am Lauf gespeichert.
_Code_: `runEvent` (Typen `start`, `step`, `result`, `log`, `status`, `end`, `undo`, `undo-result`)
_Avoid_: Nachricht, Meldung, Event-Log

**Fehlerklasse**:
Die grobe Einordnung eines fehlgeschlagenen oder abgebrochenen Laufs: Assertion fehlgeschlagen, Umgebungsfehler, Tool-/Testfehler oder Abbruch (vom Nutzer beendet).
_Code_: `errorClass` (Werte `assertion`, `environment`, `tool`, `abort`)
_Avoid_: Fehlertyp, Fehlerkategorie

**Voraussetzung**:
Stammdaten, Personas oder Zugänge der Umgebung, die ein Szenario vor dem Start braucht.
_Code_: `prerequisites` (`personas`, `masterData`, `database`)
_Avoid_: Precondition, Abhängigkeit

**Report**:
Das herunterladbare ZIP zu einem fehlgeschlagenen Lauf, das wir zur Analyse bekommen.
_Code_: `report` (`GET /api/runs/<id>/report`)
_Avoid_: Fehlerbericht, Log-Paket

### Rückbau

**Lauf-Protokoll**:
Die schrittweise geführte Liste der von einem Lauf angelegten oder geänderten Objekte samt Gegenschritt.
_Code_: `runLog` (Tabelle `run_log`, `GET /api/runs/<id>/run-log`)
_Avoid_: Undo-Log, Aufräumliste, Journal

**Undo**:
Das Zurückbauen der Objekte eines Laufs anhand des Lauf-Protokolls.
_Code_: `undo` (Lauf-Modus `undo`, Eintrag-Status `reverted`, `skipped`, `failed`, `open`, `discarded`)
_Avoid_: Rollback, Cleanup, Aufräumen

**Reversibilität**:
Die Angabe eines Szenarios, ob sein Undo vollständig, teilweise oder nicht möglich ist.
_Code_: `reversibility` (Werte `full`, `partial`, `none`)
_Avoid_: Rückbaubarkeit, Undo-Fähigkeit

### Freigabe

**Freigabe**:
Der Zustand eines Szenarios, das in unserer Testumgebung erfolgreich gelaufen ist und dem Kunden ausgeliefert werden darf (`released`, sonst `draft`).
_Code_: `status` (`released`, `draft`)
_Avoid_: Abnahme, Release

## Namens-Konvention

- Bezeichner in camelCase (Felder, Funktionen, Variablen) und PascalCase (Typen, Klassen). Konstanten und Env-Variablen in UPPER_SNAKE_CASE.
- YAML- und JSON-Schlüssel in camelCase, Enum-Werte in JSON, YAML und DB in lowercase kebab-case (`partial`, `undo-result`). Enum-Konstanten in Java und TypeScript in UPPER_SNAKE_CASE.
- REST-Pfade in lowercase kebab-case mit englischen Plural-Substantiven (`/api/scenarios`, `/api/runs/<id>/run-log`).
- DB-Tabellen und -Spalten in snake_case (`run`, `run_log`, `error_class`).
- Pakete und Verzeichnisse in lowercase (Ziel: `com.echoton.basis.run`), Dateinamen im Frontend und in der Runtime in kebab-case.
- Der Präfix `BASIS_` (Env) und `basis.` (Properties) bleibt. Nicht übersetzt werden Fachdaten eines Testpakets (Szenario-IDs, Personennamen im Beispiel).

## Sprache im Code

Ziel ist Englisch im Code und in Kommentaren (Stand Phase A: Oberfläche umgestellt, Interna folgen in Phase B, siehe `docs/naming-map.md`): Bezeichner, Dateinamen, Konfigurationsschlüssel, API-Felder, Ereignistypen, DB-Schema und Testnamen. Deutsch bleibt nur, was ein Fachtester oder Betreiber liest: UI-Texte, Fehlermeldungen und Hinweise an sie, die Betriebsdoku (`README.md`, `docs/*.md`, ADRs) und dieses Glossar. In der Doku stehen Feld-, Pfad- und Klassennamen in der englischen Schreibweise des Codes.
