# Basis für fachliche Tests

Monorepo der Basis (siehe `docs/requirements.md`, `GLOSSARY.md`, `docs/adr/`).

| Teil | Pfad | Bauen und testen (je ein Aufruf) | Coverage |
|---|---|---|---|
| Backend (Quarkus, Maven) | `backend/` | `mvn verify` | `backend/target/jacoco-report/index.html` |
| Frontend (Angular) | `frontend/` | `npm run verify` (nach `npm ci`) | Konsole, `frontend/coverage/` |
| Runtime-Bibliothek | `runtime/` | `npm run verify` (nach `npm ci`) | Konsole (c8), `runtime/coverage/` |
| Vertrag Backend und Runtime | `contract/` | von Backend- und Runtime-Tests gelesen | |
| Beispielpaket | `example-package/` | leeres `manifest.yaml` | |
| Dummy-App (Testhilfe) | `dummy-app/` | startet über `runtime/tests/support/umgebung.ts` | |

Die Runtime-Tests brauchen Docker (Keycloak als Testcontainer) und Chromium (`./node_modules/.bin/playwright install chromium`).

Konfiguration einer Instanz: `docs/konfiguration.md`. Der Basic-Auth-Zugang kommt aus `basicAuth` der Konfiguration, alles außer `/q/health` verlangt ihn.

Testpaket: Verzeichnis `basis.paket.verzeichnis` (Env `BASIS_PAKET_VERZEICHNIS`, Default `/opt/package`). Ein ungültiges Manifest
bricht den Start mit klarer Meldung ab. Pflichtfelder je Szenario: `id`, `titel`, `pfad` (Bereich, Feature, Szenario),
`text` (Markdown-Datei im Paket), optional `tags`.

Paketverwaltung und Update-Sicherheit (`docs/betrieb.md`, Abschnitt "Image-Update"):
- `runtime` (Pflicht, SemVer-Spanne wie `>=0.1.0 <1.0.0`, `^0.1.0`, `~1.2.3`): Passt die Runtime der Basis nicht hinein, startet das Tool nicht.
  Die Runtime-Version liest das Backend aus `package.json` der Runtime (`basis.runtime.package-json`, im Image `/opt/basis/runtime/package.json`).
- `status` je Szenario: `released` (Default) oder `draft`. Die UI und `POST /api/laeufe` kennen `draft` nur bei `draftSichtbar: true`.
- `textHash` je Szenario (optional, in Anführungszeichen): Hash der Textversion, aus der der Code entstand (die ersten 12 Zeichen oder der volle SHA-256 des
  Szenariotexts als Hex, über die Bytes der Datei: Zeilenenden und Leerzeichen zählen). Weicht er vom aktuellen Text ab, liefert `GET /api/szenarien` `veraltet: true` und die UI zeigt "Code veraltet". Der Lauf ist weiter möglich.
- `GET /api/paket` liefert Name, Version, Runtime-Spanne und `warnungen`. Fehlt im Paket ein Undo-Handler, den offene Protokolle referenzieren, steht dort
  eine Warnung, und der Start loggt sie (`WARN`). Die UI zeigt sie oben an.

Läufe: `POST /api/laeufe` (`{"szenarioId": "...", "name": "..."}`, optional `name` für Nachvollziehbarkeit) startet einen Lauf (`202`),
`GET /api/laeufe/<id>` liefert Status, Fehlerklasse und Schritte, `GET /api/laeufe/<id>/ereignisse` ist der Live-Strom (SSE) bis zum Endstatus, `GET /api/laeufe/letzte` liefert je Szenario den letzten Lauf (Liste in der UI).
`GET /api/laeufe/historie?limit=` liefert die jüngsten Läufe (Default 100, max. 500, neueste zuerst) mit Name, Zeitpunkt, Ergebnis,
Szenario-Version (die ersten 12 Hex-Zeichen des SHA-256 des Szenariotexts zum Start) und Paketversion; die UI zeigt sie als Tabelle und hat ein optionales Namensfeld.
Die Aufbewahrung (`retentionTage`) löscht beim Start und alle 6 Stunden beendete Läufe samt `runs/<id>/` nach Ablauf. Läufe mit Undo-Einträgen bleiben erhalten.
Pro Instanz läuft ein Lauf, weitere Starts warten: `GET /api/laeufe/warteschlange` liefert `aktuell` und `wartend`.
`POST /api/laeufe/<id>/abbruch` bricht einen wartenden oder laufenden Lauf ab (`202`, bereits beendet: `409`). Ein Abbruch
beendet den Kindprozess, das Protokoll bleibt, der Lauf zählt als fehlgeschlagen (Meldung "Vom Nutzer abgebrochen", Fehlerklasse `abbruch`), ein Undo startet nicht. Zeitlimit je Szenario: `zeitlimitMinuten` im Manifest, sonst `szenarioZeitlimitMinuten` (Default 10).
Ein Szenario braucht dafür `spec` (Playwright-Datei relativ zum Paket) im Manifest. Lauf-Status und Ereignisse liegen in `<basis.daten.pfad>/db.sqlite`
(Default `/data`, Flyway-Migrationen beim Start), Ergebnisdateien in `<basis.daten.pfad>/runs/<lauf-id>/`. Schnittstelle zur Runtime: ADR 0001, Vertrag: `contract/`.

Personas in Szenarien: `const p = await personas(browser, ['antragsteller', 'sachbearbeiter'])` deklariert die benötigten Personas
(unbekannte scheitern sofort als Umgebungsfehler), `p.als('sachbearbeiter', async (seite) => ...)` öffnet je Aufruf einen eigenen
Browser-Kontext. Der `storageState` je Persona liegt in `<basis.daten.pfad>/sessions/<persona>.json` und wird bis zum Ablauf
weiterverwendet, danach folgt ein neuer Login. Beispiel: `runtime/fixtures/personas-wechsel.spec.ts`.

Lauf-Protokoll (ADR 0002): Ein Szenario ruft nach jeder Erzeugung `registerUndo({ typ, id, handler, params })` aus der Runtime auf. Der Aufruf kehrt erst
nach dem Schreiben in SQLite (Tabelle `lauf_undo`) zurück und wirft, wenn das Backend den Eintrag ablehnt. `GET /api/laeufe/<id>/protokoll` liefert die Einträge
je Lauf (Typ, Objekt-ID, Handler, Parameter), die UI zeigt die angelegten Objekte im Lauf. Beispiel: `runtime/fixtures/undo.spec.ts`.

Undo (ADR 0002): `POST /api/laeufe/<id>/undo` startet für einen beendeten Lauf (auch fehlgeschlagen oder abgebrochen, auch nach einem Neustart) einen eigenen Lauf im Modus `undo`
(`202`, Antwort ist der Undo-Lauf mit `modus: "undo"` und `undoVon`; `409` bei laufendem Lauf, ohne offene Einträge oder wenn schon ein Undo eingereiht ist). Nie automatisch. Bricht ein Undo zwischen Gegenschritt und Meldung ab, bleibt der Eintrag offen und der nächste Undo überspringt ihn mit Warnung, weil der Zustand abweicht.
Der Undo-Lauf ist ein Spec der Runtime (`dist/undo.config.js`, Property `basis.undo.konfiguration`): Er liest die offenen Einträge in umgekehrter Reihenfolge,
meldet die Personas aus `params.persona` an und lädt den Handler (`handler` ist ein Pfad relativ zum Paket) mit den benannten Exporten `check(kontext)` und `undo(kontext)`.
`check` liefert `true` oder `{ ok: false, hinweis }`: bei abweichendem Zustand wird das Objekt übersprungen (Warnung), sonst läuft `undo`. Der Kontext bietet `typ`, `id`, `params` und `als(persona, aktion)`.
Ergebnis je Objekt: `zurueckgebaut`, `uebersprungen` oder `fehlgeschlagen` (steht im Protokoll und im Live-Strom des Undo-Laufs; fehlgeschlagene Einträge bleiben offen und lassen sich per erneutem Undo wiederholen).
`GET /api/laeufe/offene-undo` listet Läufe mit offenen Einträgen (Hinweis in der UI), `POST /api/laeufe/<id>/undo/verwerfen` verwirft sie bewusst. Beispiel-Handler: `runtime/fixtures/undo-paket/undo/datei.ts`.

Daten-Modus: Ein Szenario ruft `dataReady()` auf, sobald seine Testdaten stehen, und meldet mit `await reportResult({ art, name, wert })` (`art`: `id`, `login` oder `link`, ein Link beginnt mit `http(s)://`)
IDs, Logins und Links. Im Daten-Modus (`POST /api/laeufe` mit `"datenModus": true`, Env `BASIS_DATEN_MODUS=1`) endet der Lauf an `dataReady()` als bestanden, im normalen Modus läuft das Szenario weiter.
Ruft ein Szenario im Daten-Modus `dataReady()` nie auf, scheitert der Lauf als Tool-Fehler. `dataReady()` gehört in den Testkörper, nicht in `schritt()`.
Das Manifest schaltet den Daten-Modus mit `datenModus: false` je Szenario ab (Default `true`), die UI bietet "Nur Daten anlegen" dann nicht an und die API lehnt den Start mit `400` ab.
Die Ergebnisse liefert `GET /api/laeufe/<id>` als `ergebnisse` und der Live-Strom als Ereignis `ergebnis`, die UI zeigt sie im Lauf. Ein Lauf im Daten-Modus trägt `datenModus: true`, ein automatisches Undo gibt es dort nie. Je Lauf sind höchstens 200 Ergebnisse mit je 500 Zeichen Name und Wert erlaubt.
Beispiele: `runtime/fixtures/daten.spec.ts`, `runtime/fixtures/daten-dummy-app.spec.ts`.

Basis-Image: `docker build -t basis:dev .`. Veröffentlichung per Pipeline (`.github/workflows/basis-image.yml`, Tag `v<version>`),
Paket-Image-Vorlage `example-package/Dockerfile`, Smoke-Test `scripts/smoke-paket-image.sh`, Betrieb beim Kunden: `docs/betrieb.md`.

## Konfiguration

- Basic-Auth-Zugang (verpflichtend, sonst bricht der Start ab): `BASIS_AUTH_USER` und `BASIS_AUTH_PASSWORD` als Env
  oder als Docker-Secret (Dateien `/run/secrets/basis.auth.user`, `/run/secrets/basis.auth.password`).
  Der Healthcheck im Image liest die Env-Variablen, bei Secrets-Betrieb muss er angepasst werden.
- Testpaket: Verzeichnis `basis.paket.verzeichnis` (Env `BASIS_PAKET_VERZEICHNIS`, Default `/opt/package`).
  Ein ungültiges Manifest bricht den Start mit klarer Meldung ab. Pflichtfelder je Szenario: `id`, `titel`,
  `pfad` (Bereich, Feature, Szenario), `text` (Markdown-Datei im Paket), optional `tags`, `zeitlimitMinuten`, `status`, `textHash`,
  `reversibilitaet` (`vollstaendig`, `teilweise`, `nicht-moeglich`, Default `nicht-moeglich`) und `voraussetzungen`
  (`personas`: Namen, `stammdaten`: Namen, `datenbank`: true/false). Bei `nicht-moeglich` verlangt der Start in der UI eine
  Bestätigung, die API antwortet ohne `"bestaetigt": true` mit `409`. Vor dem Start des Testprozesses prüft das Backend
  Personas gegen `personas` und Stammdaten gegen `stammdaten` der Instanzkonfiguration. Fehlt etwas, endet der Lauf als
  Umgebungsfehler "Voraussetzung nicht erfüllt: …", ohne dass Daten angelegt werden. Szenarien mit `datenbank: true` sind ohne
  `datenbankZugang: true` in der Konfiguration "nicht verfügbar" (`GET /api/szenarien`: `verfuegbar`, `nichtVerfuegbarGrund`)
  und nicht startbar (`409`). Szenarien mit Tag `smoke` empfiehlt die UI als ersten Lauf.
  Pflicht im Manifest: `runtime`.

## Test-Konventionen (TDD)

- **API-Seam** (primär): Black-Box gegen die HTTP-API, nur beobachtbares Verhalten. Das Beispiel läuft als
  `@QuarkusTest` im Prozess, spätere Container-Tests folgen derselben Konvention. Beispiel: `backend/src/test/java/com/echoton/basis/status/StatusApiTest.java`.
- **Modul-Seam**: schneller Test an der öffentlichen Schnittstelle eines Moduls, nie interne Aufrufe.
  Beispiele: `BasisStatusTest.java` (`@QuarkusTest`), `runtime/tests/version.spec.ts`,
  `frontend/src/app/app.spec.ts`.
- **Seam gegen Dummy-App**: Persona-Login über die echte OIDC-Maske, Keycloak als Testcontainer.
  Beispiel: `runtime/tests/persona-login.spec.ts`.
- Testnamen beschreiben das Verhalten auf Deutsch. Coverage: mindestens 80 % je Teilprojekt, erzwungen von der CI (`docs/coverage.md`).
