# Fachliche Test-Unterstützung

Ein Tool, das Kunden bei fachlichen Tests hilft: Es führt textuell beschriebene Szenarien gegen eine Kunden-Anwendung aus und erzeugt auf Wunsch Testdaten für manuelle Tests. Die Basis ist projektneutral, Projektspezifisches kommt von außen.

## Language

### Test-Inhalt

**Szenario**:
Ein fachlicher Test, beschrieben als Text und umgesetzt als ausführbarer Code.
_Avoid_: Testfall, Test, Skript

**Szenariotext**:
Die fachliche Beschreibung eines Szenarios, aus der der Code entsteht.
_Avoid_: Spezifikation, Story

**Testpaket**:
Die projektspezifische Sammlung freigegebener Szenarien samt Manifest, die auf der Basis läuft.
_Avoid_: Testsuite, Plugin, Projektpaket

**Basis**:
Der projektneutrale, wiederverwendbare Teil des Tools. Er kennt keine Projektspezifika.
_Avoid_: Kern, Framework, Plattform

**Smoke-Lauf**:
Ein kleiner Satz Szenarien, die nur lesen oder reversibel sind und prüfen, ob die Umgebung grundsätzlich passt.
_Avoid_: Sanity-Check, Vorabtest

### Beteiligte Systeme und Rollen

**App under test (AUT)**:
Das Kundensystem, das getestet wird.
_Avoid_: Zielsystem, Testobjekt, SUT

**Instanz**:
Eine laufende Installation der Basis mit Testpaket für genau eine Zielumgebung.
_Avoid_: Deployment, Mandant

**Persona**:
Ein benannter Testbenutzer mit Rolle in der App under test.
_Avoid_: Testuser, Account, Benutzerprofil

**Fachtester**:
Der Mensch beim Kunden, der Szenarien startet und Ergebnisse prüft.
_Avoid_: Anwender, Endnutzer

### Ausführung

**Lauf**:
Eine einzelne Ausführung eines Szenarios mit Ergebnis.
_Avoid_: Run, Durchlauf, Testlauf

**Daten-Modus**:
Ein Lauf, der nur die Testdaten eines Szenarios anlegt und danach erfolgreich endet.
_Avoid_: Seed-Modus, Setup-Modus

**Fehlerklasse**:
Die grobe Einordnung eines fehlgeschlagenen oder abgebrochenen Laufs: Assertion fehlgeschlagen, Umgebungsfehler, Tool-/Testfehler oder Abbruch (vom Nutzer beendet).
_Avoid_: Fehlertyp, Fehlerkategorie

**Voraussetzung**:
Stammdaten, Personas oder Zugänge der Umgebung, die ein Szenario vor dem Start braucht.
_Avoid_: Precondition, Abhängigkeit

**Report**:
Das herunterladbare ZIP zu einem fehlgeschlagenen Lauf, das wir zur Analyse bekommen.
_Avoid_: Fehlerbericht, Log-Paket

### Rückbau

**Lauf-Protokoll**:
Die schrittweise geführte Liste der von einem Lauf angelegten oder geänderten Objekte samt Gegenschritt.
_Avoid_: Undo-Log, Aufräumliste, Journal

**Undo**:
Das Zurückbauen der Objekte eines Laufs anhand des Lauf-Protokolls.
_Avoid_: Rollback, Cleanup, Aufräumen

**Reversibilität**:
Die Angabe eines Szenarios, ob sein Undo vollständig, teilweise oder nicht möglich ist.
_Avoid_: Rückbaubarkeit, Undo-Fähigkeit

### Freigabe

**Freigabe**:
Der Zustand eines Szenarios, das in unserer Testumgebung erfolgreich gelaufen ist und dem Kunden ausgeliefert werden darf (`released`, sonst `draft`).
_Avoid_: Abnahme, Release
