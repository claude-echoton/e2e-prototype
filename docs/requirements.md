# Anforderungen: Tool für fachliche Tests

Stand: 2026-12-01. Ergebnis eines Brainstormings, noch nicht im Detail abgenommen.

## Ziel

Ein Tool, das Kunden bei fachlichen Tests unterstützt. Szenarien werden bei uns textuell beschrieben und per LLM in Playwright-Code (TypeScript) umgesetzt. Das Tool läuft beim Kunden als Container und führt die ausgelieferten Szenarien gegen die App under test aus. Es kann außerdem Testdaten für manuelle Tests erzeugen und, wenn möglich, wieder zurückbauen.

Die Basis ist projektneutral und wiederverwendbar. Projektspezifisches kommt als Testpaket und Konfiguration von außen.

## Begriffe

- **App under test (AUT):** Das Kundensystem, das getestet wird. Es verlangt OIDC-Login.
- **Szenario:** Ein fachlicher Test, beschrieben als Text, umgesetzt als Code.
- **Testpaket:** Verzeichnis mit Manifest, Szenariotexten, generiertem Code und Metadaten für ein Projekt.
- **Persona:** Benannter Testbenutzer mit Rolle, Benutzername und Passwort aus der Konfiguration.
- **Lauf:** Eine Ausführung eines Szenarios.
- **Lauf-Protokoll:** Schrittweise geschriebene Liste der angelegten oder geänderten Objekte mit Gegenschritt. Grundlage für Undo.

## Akteure

- **Fachtester (Kunde):** wählt Szenarien, startet Läufe, prüft Ergebnisse, lädt Reports.
- **Test-Autor (wir):** beschreibt Szenarien, lässt sie per LLM umsetzen, prüft und gibt sie frei.
- **Betreiber (Kunde-IT):** deployt den Container, konfiguriert Zugänge, Allowlist und Personas.
- **Support (wir):** wertet Fehlerreports aus, liest bei Bedarf in der Kunden-DB.

## Use Cases

1. **Szenario ausführen:** Tester wählt einen Test aus der Liste, startet ihn und sieht Status, Schritte (live) und Ergebnis.
2. **Testdaten erzeugen:** Szenario im Modus "nur Daten anlegen". Das Tool zeigt, was entstanden ist (IDs, Logins, Links), damit manuell weitergetestet werden kann.
3. **Testdaten zurückbauen:** Undo eines Laufs über das Lauf-Protokoll, soweit das Szenario Reversibilität deklariert.
4. **Fehlerreport senden:** Bei Fehlschlag Report-Bundle als ZIP herunterladen und per `mailto:`-Link an uns schicken.
5. **Szenario erstellen:** Text schreiben, per LLM umsetzen, prüfen, testen, freigeben, im Testpaket ausliefern.
6. **Projekt onboarden:** Basis plus Konfiguration plus Testpaket ergeben ein Image.
7. **Rollenbasierter Workflow testen:** Ein Szenario wechselt zwischen Personas, z. B. Antragsteller legt an, Sachbearbeiter genehmigt.
8. **Diagnose:** Wir lesen bei Bedarf direkt in der Kunden-DB.

## Entscheidungen

### Testgegenstand und Architektur

- Der Kern ist UI-Test per Browser-Automatisierung (Playwright). API-Aufrufe und DB-Zugriffe sind Hilfsmittel für Setup und Prüfung.
- Das LLM läuft nur bei uns. Der Kunde bekommt geprüften Code und braucht für das Tool keinen Internetzugang. Der Kunde schreibt keine Szenarien selbst.
- Pro Zielumgebung läuft eine eigene Instanz mit fester Konfiguration. Es gibt keinen Umgebungsumschalter.
- Pro Instanz läuft immer nur ein Lauf. Weitere Starts kommen in eine Warteschlange.

### Authentifizierung

- **Tool:** Ein gemeinsamer Basic-Auth-Zugang, konfiguriert per Env oder Secret. Keine Rollen im Tool. Beim Start ist ein optionales Namensfeld möglich, damit Nachvollziehbarkeit bleibt.
- **AUT:** Login über die echte OIDC-Login-Maske des Kunden-IdP. Session pro Persona als `storageState` gecacht. Kein IdP-Mock, keine Token-Injection.
- **Personas:** Benannte Testbenutzer in der Konfiguration. Ein Szenario deklariert die benötigten Personas und kann innerhalb eines Laufs wechseln (je Persona ein Browser-Kontext, nacheinander). Der Kunde stellt die Konten bereit, ohne MFA. Wir legen keine Benutzer im IdP an.

### Datenbank

- Die Kunden-DB ist kein Betriebsbestandteil des Tools. Sie ist pro Szenario optional, für Setup, Prüfung und unsere Diagnose.
- Ohne DB-Zugang laufen alle Szenarien, die sie nicht brauchen. Die anderen sind als "nicht verfügbar" markiert.
- Direktes Schreiben in die Kunden-DB nur, wenn das Szenario es ausdrücklich deklariert.

### Undo

- Das Lauf-Protokoll wird schrittweise geschrieben. Jede Erzeugung wird mit Objekt-ID, Typ und Gegenschritt sofort festgehalten, bevor der nächste Schritt läuft. Es übersteht Neustarts und Abstürze.
- Das Zurückbauen läuft über Gegenschritte pro Objekt, bevorzugt über UI oder API der App. Keine DB-Snapshots, kein DB-Rollback.
- Ein Präfix oder Tag an den Daten ist in den meisten Fällen nicht möglich. Das Protokoll ist deshalb die Grundlage. Szenarien sollen in Freitextfeldern eindeutige Werte mit Zufallsanteil verwenden, ohne Zwang.
- Vor jedem Gegenschritt prüft das Tool, ob das Objekt existiert und im erwarteten Zustand ist. Sonst wird der Schritt mit Warnung übersprungen. Ergebnis pro Objekt: zurückgebaut, übersprungen oder fehlgeschlagen.
- Nach Fehlschlag oder Abbruch gibt es kein automatisches Undo. Der Zustand bleibt für die Analyse erhalten, Undo löst der Nutzer manuell aus. Im Modus "nur Daten anlegen" gibt es nie ein automatisches Undo.
- Jedes Szenario deklariert Undo als vollständig, teilweise oder nicht möglich. Das Tool zeigt das vor dem Start an. Bei "nicht möglich" gibt es eine Warnung oder Bestätigung.
- Offene Undo-Einträge zeigt die UI als Hinweis.
- Die Runtime stellt `registerUndo({ objectType, id, handler, params })` bereit. Das Szenario ruft es direkt nach jeder Erzeugung auf. Gespeichert werden Handler-Name und Parameter, nicht Code. Die Handler (Undo und `check`) liegen im Testpaket, das LLM erzeugt sie zusammen mit dem Anlegen-Schritt, der Review prüft sie mit. Ob ein Gegenschritt über UI, API oder DB läuft, bestimmt das Projekt. Details: ADR 0002.
- Ein Undo läuft als eigener Lauf im Modus "undo" und funktioniert auch nach Abbruch oder Neustart.
- Ein Paket-Update darf Handler, die offene Protokolle referenzieren, nicht entfernen oder umbenennen. Das Tool warnt beim Start.

### Testpaket

- Verzeichnis mit `manifest.yaml` (Version, kompatible Runtime-Versionsspanne), Szenariotext (Markdown), `*.spec.ts` (ein Szenario je Datei), Undo-Handlern, gemeinsamen Bausteinen und Metadaten. Quarkus liest Baum und Metadaten aus dem Manifest und parst kein TypeScript.
- Die Runtime-Bibliothek `@<basis>/runtime` liefert die Basis mit. Zusätzliche npm-Abhängigkeiten eines Pakets werden beim Image-Build installiert, nie beim Kunden.
- Auslieferung als neues Image auf Basis des veröffentlichten Basis-Images. Kein Upload in der UI.
- Basis und Paket sind getrennt versioniert (SemVer). Ein Basis-Update erfordert nur bei einem Major-Wechsel der Runtime ein neues Paket.
- **Daten-Modus:** Das Szenario ruft `dataReady()` an der passenden Stelle auf. Im Daten-Modus endet der Lauf dort erfolgreich, im normalen Modus läuft er weiter. Mit `reportResult(...)` meldet das Szenario IDs, Logins und Links, die die UI anzeigt. Szenarien ohne Daten-Modus sind im Manifest mit `dataMode: false` markiert, die UI bietet ihn dann nicht an.
- Szenarien sind in sich abgeschlossen und bauen ihre Vorbedingungen selbst auf. Wiederverwendbare Setup-Schritte liegen als gemeinsame Bausteine im Paket. Szenarien werden nicht verkettet. Stammdaten der Umgebung darf ein Szenario voraussetzen, wenn es sie im Manifest deklariert.
- Das Manifest markiert jedes Szenario als `released` oder `draft`. Die UI zeigt nur `released`. `draft` ist per Config sichtbar schaltbar. Freigeben oder Sperren geht nur über ein neues Paket.
- Szenariotext und Code stehen nebeneinander. Das Manifest hält den Hash der Textversion fest, aus der der Code entstand. Ein geänderter Text macht den Code veraltet.
- Metadaten je Szenario: Titel, Beschreibung, Hierarchiepfad, Tags (u. a. `smoke`), Reversibilität, benötigte Personas, Voraussetzungen (DB, Stammdaten), Zeitlimit.

### UI

- Einfache, hierarchische Liste (Bereich, Feature, Szenario).
- Pro Eintrag: Status, letzter Lauf, Start-Button, Reversibilität, Verfügbarkeit.
- Laufansicht mit Live-Fortschritt, Ergebnis, Fehlerklasse, Download des Reports und Undo-Button.
- Der Szenariotext ist als Beschreibung sichtbar.

### Fehler und Reports

- Fehlerklassen: Assertion fehlgeschlagen (App-Verhalten weicht ab), Umgebungsfehler (App oder IdP nicht erreichbar, Login fehlgeschlagen, Timeout), Tool-/Testfehler (Selektor, Exception im Szenariocode), Abbruch (vom Nutzer beendet).
- Report-Inhalt: Szenario-ID und -Version, Paketversion, Schrittverlauf, Fehlermeldung und -klasse, Logs, Screenshots, Playwright-Trace, Umgebungsinfo.
- Maskiert werden bekannte Secrets (konfigurierte Passwörter, Basic-Auth-Zugang) in Logs und Trace-Texten. Fachliche Daten werden nicht automatisch maskiert. Screenshots und Traces sind per Config abschaltbar.
- Der Login in die App läuft in einem eigenen Kontext ohne Tracing und liefert nur den `storageState`. Passwörter landen so nicht im Trace.
- Trace und Screenshots werden nur bei Fehlschlag oder Abbruch aufgezeichnet.
- Restrisiko: Session-Cookies und Tokens im Trace. Der Report-Download weist darauf hin, ebenso darauf, dass Screenshots und Traces Daten aus der Testumgebung enthalten.
- Kein Mailversand aus dem Container. Download als ZIP plus `mailto:`-Link mit vorbefülltem Betreff und Text. Der Tester hängt das ZIP selbst an.

### Laufzeit

- Zeitlimit pro Szenario, Default 10 Minuten, im Manifest überschreibbar.
- Der Nutzer kann einen Lauf abbrechen. Ein Abbruch zählt wie ein Fehlschlag.

### Speicherung

- Lauf-Historie und Lauf-Protokolle liegen in SQLite, Reports, Traces und Screenshots als Dateien, beides in einem gemounteten Volume und nicht in der Kunden-DB.
- Layout: `/data/db.sqlite`, `/data/runs/<run-id>/`, `/data/sessions/` (`storageState` je Persona, nur für den Container-Benutzer lesbar, nie im Report-ZIP), `/config/config.yaml` (schreibgeschützt). Das Testpaket liegt im Image unter `/opt/package`.
- SQLite-Migrationen laufen beim Start automatisch (Flyway). Offene Undo-Einträge bleiben nach einem Update ausführbar.
- Aufbewahrung konfigurierbar, Default 30 Tage. Undo-Protokolle bleiben, bis das Undo erledigt oder bewusst verworfen wurde.

### Sicherheit

- Die Konfiguration enthält eine Allowlist erlaubter Ziel-URLs für App und IdP. Das Tool verweigert den Start, wenn die konfigurierte URL nicht darin steht.
- Zugangsdaten stehen nur in der Konfiguration und nie im Report.
- Nachvollziehbar sind: wer (freies Namensfeld), wann, welches Szenario, mit welcher Szenario- und Paketversion.

### Konfiguration

- Eine YAML-Datei im gemounteten Volume enthält alles Nicht-Geheime: URLs, Allowlist, Personas ohne Passwort, Retention, Zeitlimits, Sichtbarkeit von `draft`.
- Geheimnisse (Basic-Auth-Zugang, Persona-Passwörter) kommen per Env oder Docker-Secret und werden in der YAML nur referenziert.
- Beim Start wird die Konfiguration validiert. Fehlt etwas oder ist die Allowlist verletzt, bricht das Tool mit klarer Meldung ab.

### Sprache und Datenschutz

- Die UI ist nur auf Deutsch, ohne i18n-Gerüst. Barrierefreiheit ist kein explizites Ziel, es gilt der saubere Standard (semantisches HTML, Tastaturbedienung).
- Keines der Projekte enthält personenbezogene Daten. Testdaten sind synthetisch, Reports enthalten keine personenbezogenen Daten. Eine Maskierung dafür ist nicht nötig.
- Die Persona-Konten und Stammdaten der Umgebung verantwortet der Kunde.
- Gilt als Annahme der Basis: Kommt ein Projekt mit personenbezogenen Daten, muss die Entscheidung neu bewertet werden.

### Betrieb

- Container, zustandsarm bis auf das Volume. Konfiguration per Env und Volume, Healthcheck, Logs auf stdout.
- Kein Internetzugang beim Kunden angenommen. Keine Laufzeitabhängigkeit von Cloud- oder LLM-Diensten.
- Technologie: Quarkus (Java 21), Angular über Quinoa, SQLite, Testpakete in TypeScript mit Playwright Test. Details: ADR 0001.
- Der Betreiber stellt sicher, dass das Tool nur über TLS erreichbar ist (Reverse Proxy oder Ingress). Das gehört in die Betriebsdoku.
- Test der Basis: `@QuarkusTest`, Playwright Test für die Runtime, Ende-zu-Ende gegen eine Dummy-App mit Keycloak als Testcontainer.

### Qualitätssicherung bei uns

- Der LLM-Code wird von einem Menschen im Review geprüft.
- Das Szenario läuft mindestens einmal erfolgreich in unserer parallelen Testumgebung, die die Kunden-Umgebung nachbildet. Ein Freigabe-Lauf beim Kunden ist nicht praktikabel. Wenn Reversibilität deklariert ist, gehört ein Undo-Lauf dazu.
- Erst danach wird es `released`. Der Nachweis (Lauf-ID, Datum, Umgebung) kommt ins Manifest. Der Kunde bekommt nur freigegebenen Code.
- Der erste Lauf beim Kunden ist damit der erste Lauf gegen die echte Umgebung. Abweichungen zwischen Nachbau und Kunden-Umgebung (Version, Stammdaten, Rollen, IdP-Konfiguration) sind ein bekanntes Risiko. Zwei Maßnahmen:
  - **Smoke-Lauf:** Ein kleiner Satz Szenarien, die nur lesen oder reversibel sind, im Manifest als `smoke` markiert. Er prüft Login, Personas und Stammdaten, bevor fachlich getestet wird. Das Tool empfiehlt ihn beim Start als Erstes.
  - **Voraussetzungs-Check:** Am Szenario-Start prüft das Tool die im Manifest deklarierten Stammdaten und Personas. Fehlt etwas, meldet es "Voraussetzung nicht erfüllt: …" als Umgebungsfehler, bevor Daten angelegt werden.

## Offene Punkte

- Restrisiko Tokens und Cookies in Traces: Klären, ob der Hinweis im Report-Download reicht.
