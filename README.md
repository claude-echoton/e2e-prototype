# Basis für fachliche Tests

Monorepo der Basis (siehe `docs/requirements.md`, `GLOSSARY.md`, `docs/adr/`).

| Teil | Pfad | Bauen und testen (je ein Aufruf) | Coverage |
|---|---|---|---|
| Backend (Quarkus, Maven) | `backend/` | `mvn verify` | `backend/target/jacoco-report/index.html` |
| Frontend (Angular) | `frontend/` | `npm run verify` (nach `npm ci`) | Konsole, `frontend/coverage/` |
| Runtime-Bibliothek | `runtime/` | `npm run verify` (nach `npm ci`) | Konsole (c8), `runtime/coverage/` |
| Vertrag Backend und Runtime | `contract/` | von Backend- und Runtime-Tests gelesen | |
| Beispielpaket | `example-package/` | leeres `manifest.yaml` | |
| Dummy-App (Testhilfe) | `dummy-app/` | startet über `runtime/tests/support/environment.ts` | |

Die Runtime-Tests brauchen Docker (Keycloak als Testcontainer) und Chromium (`./node_modules/.bin/playwright install chromium`).

Konfiguration einer Instanz: `docs/konfiguration.md`. Der Basic-Auth-Zugang kommt aus `basicAuth` der Konfiguration, alles außer `/q/health` verlangt ihn. Namen von Feldern, Pfaden, Env-Variablen und Klassen sind Englisch, die Zuordnung zu den früheren deutschen Namen steht in `docs/naming-map.md` Die Regeln stehen im `GLOSSARY.md`, Abschnitt "Sprache im Code".

Testpaket: Verzeichnis `basis.package.directory` (Env `BASIS_PACKAGE_DIRECTORY`, Default `/opt/package`). Ein ungültiges Manifest
bricht den Start mit klarer Meldung ab. Pflichtfelder je Szenario: `id`, `title`, `path` (Bereich, Feature, Szenario),
`text` (Markdown-Datei im Paket, üblich unter `texts/`), optional `tags`.

Das Testpaket braucht ein `package.json` mit `"type": "module"` im Paketverzeichnis. Ohne es lädt Playwright das Paket als CommonJS, und der ESM-Reporter der Runtime bricht den Lauf mit `SyntaxError: Unexpected token 'export'` (Fehlerklasse `tool`) ab. Beispiel: `dev-package/package.json`.

Lokal starten (Dev-Modus, `cd backend && mkdir -p target/dev-data && mvn quarkus:dev`): Das Profil `%dev` nutzt `target/dev-data` als Datenverzeichnis, die Test-Konfiguration samt Secrets aus `backend/src/test/resources/config/`, das Paket `dev-package/` und die gebaute Runtime in `runtime/dist` (vorher `npm ci && npm run build` in `runtime/`). Das Paket findet `@basis/runtime` über den Symlink `dev-package/node_modules/@basis/runtime` (`mkdir -p dev-package/node_modules/@basis && ln -sfn ../../../runtime dev-package/node_modules/@basis/runtime`). Die Läufe brauchen Chromium (`./node_modules/.bin/playwright install chromium` in `runtime/`). Die UI startet mit `cd frontend && npm start` auf Port 4200 und leitet `/api` per `proxy.conf.json` an das Backend auf Port 8080 weiter.

Paketverwaltung und Update-Sicherheit (`docs/betrieb.md`, Abschnitt "Image-Update"):
- `runtime` (Pflicht, SemVer-Spanne wie `>=0.1.0 <1.0.0`, `^0.1.0`, `~1.2.3`): Passt die Runtime der Basis nicht hinein, startet das Tool nicht.
  Die Runtime-Version liest das Backend aus `package.json` der Runtime (`basis.runtime.package-json`, im Image `/opt/basis/runtime/package.json`).
- `status` je Szenario: `released` (Default) oder `draft`. Die UI und `POST /api/runs` kennen `draft` nur bei `draftVisible: true`.
- `textHash` je Szenario (optional, in Anführungszeichen): Hash der Textversion, aus der der Code entstand (die ersten 12 Zeichen oder der volle SHA-256 des
  Szenariotexts als Hex, über die Bytes der Datei: Zeilenenden und Leerzeichen zählen). Weicht er vom aktuellen Text ab, liefert `GET /api/scenarios` `outdated: true` und die UI zeigt "Code veraltet". Der Lauf ist weiter möglich.
- `GET /api/package` liefert Name, Version, Runtime-Spanne und `warnings`. Fehlt im Paket ein Undo-Handler, den offene Protokolle referenzieren, steht dort
  eine Warnung, und der Start loggt sie (`WARN`). Die UI zeigt sie oben an.

Läufe: `POST /api/runs` (`{"scenarioId": "...", "name": "..."}`, optional `name` für Nachvollziehbarkeit) startet einen Lauf (`202`),
`GET /api/runs/<id>` liefert Status (`waiting`, `running`, `passed`, `failed`), Fehlerklasse (`errorClass`) und Schritte, `GET /api/runs/<id>/events` ist der Live-Strom (SSE) bis zum Endstatus, `GET /api/runs/latest` liefert je Szenario den letzten Lauf (Liste in der UI).
`GET /api/runs/history?limit=` liefert die jüngsten Läufe (Default 100, max. 500, neueste zuerst) mit Name, Zeitpunkt, Ergebnis,
Szenario-Version (die ersten 12 Hex-Zeichen des SHA-256 des Szenariotexts zum Start) und Paketversion; die UI zeigt sie als Tabelle und hat ein optionales Namensfeld.
Die Aufbewahrung (`retentionDays`) löscht beim Start und alle 6 Stunden beendete Läufe samt `runs/<id>/` nach Ablauf. Läufe mit Undo-Einträgen bleiben erhalten.
Pro Instanz läuft ein Lauf, weitere Starts warten: `GET /api/runs/queue` liefert `current` und `waiting`.
`POST /api/runs/<id>/abort` bricht einen wartenden oder laufenden Lauf ab (`202`, bereits beendet: `409`). Ein Abbruch
beendet den Kindprozess, das Protokoll bleibt, der Lauf zählt als fehlgeschlagen (Meldung "Vom Nutzer abgebrochen", Fehlerklasse `abort`), ein Undo startet nicht. Zeitlimit je Szenario: `timeLimitMinutes` im Manifest, sonst `scenarioTimeLimitMinutes` (Default 10).
Ein Szenario braucht dafür `spec` (Playwright-Datei relativ zum Paket) im Manifest. Lauf-Status und Ereignisse liegen in `<basis.data.path>/db.sqlite`
(Default `/data`, Flyway-Migrationen beim Start), Ergebnisdateien in `<basis.data.path>/runs/<run-id>/` (Playwright-Artefakte unter `output/`). Schnittstelle zur Runtime: ADR 0001, Vertrag: `contract/`.

Personas in Szenarien: `const p = await personas(browser, ['antragsteller', 'sachbearbeiter'])` deklariert die benötigten Personas
(unbekannte scheitern sofort als Umgebungsfehler), `p.as('sachbearbeiter', async (page) => ...)` öffnet je Aufruf einen eigenen
Browser-Kontext. Der `storageState` je Persona liegt in `<basis.data.path>/sessions/<persona>.json` und wird bis zum Ablauf
weiterverwendet, danach folgt ein neuer Login. Beispiel: `runtime/fixtures/personas-switch.spec.ts`.

Lauf-Protokoll (ADR 0002): Ein Szenario ruft nach jeder Erzeugung `registerUndo({ objectType, id, handler, params })` aus der Runtime auf. Der Aufruf kehrt erst
nach dem Schreiben in SQLite (Tabelle `run_log`) zurück und wirft, wenn das Backend den Eintrag ablehnt. `GET /api/runs/<id>/run-log` liefert die Einträge
je Lauf (`objectType`, Objekt-ID, Handler, Parameter), die UI zeigt die angelegten Objekte im Lauf. Beispiel: `runtime/fixtures/undo.spec.ts`.

Undo (ADR 0002): `POST /api/runs/<id>/undo` startet für einen beendeten Lauf (auch fehlgeschlagen oder abgebrochen, auch nach einem Neustart) einen eigenen Lauf im Modus `undo`
(`202`, Antwort ist der Undo-Lauf mit `mode: "undo"` und `undoOf`; `409` bei laufendem Lauf, ohne offene Einträge oder wenn schon ein Undo eingereiht ist). Nie automatisch. Bricht ein Undo zwischen Gegenschritt und Meldung ab, bleibt der Eintrag offen und der nächste Undo überspringt ihn mit Warnung, weil der Zustand abweicht.
Der Undo-Lauf ist ein Spec der Runtime (`dist/undo.config.js`, Property `basis.undo.config`): Er liest die offenen Einträge in umgekehrter Reihenfolge,
meldet die Personas aus `params.persona` an und lädt den Handler (`handler` ist ein Pfad relativ zum Paket) mit den benannten Exporten `check(context)` und `undo(context)`.
`check` liefert `true` oder `{ ok: false, hint }`: bei abweichendem Zustand wird das Objekt übersprungen (Warnung), sonst läuft `undo`. Der Kontext bietet `objectType`, `id`, `params` und `as(persona, action)`.
Ergebnis je Objekt: `reverted`, `skipped` oder `failed` (steht im Protokoll und im Live-Strom des Undo-Laufs; fehlgeschlagene Einträge bleiben offen und lassen sich per erneutem Undo wiederholen).
`GET /api/runs/open-undo` listet Läufe mit offenen Einträgen (Hinweis in der UI), `POST /api/runs/<id>/undo/discard` verwirft sie bewusst. Beispiel-Handler: `runtime/fixtures/undo-package/undo/file.ts`.

Daten-Modus: Ein Szenario ruft `dataReady()` auf, sobald seine Testdaten stehen, und meldet mit `await reportResult({ kind, name, value })` (`kind`: `id`, `login` oder `link`, ein Link beginnt mit `http(s)://`)
IDs, Logins und Links. Im Daten-Modus (`POST /api/runs` mit `"dataMode": true`, Env `BASIS_DATA_MODE=1`) endet der Lauf an `dataReady()` als bestanden, im normalen Modus läuft das Szenario weiter.
Ruft ein Szenario im Daten-Modus `dataReady()` nie auf, scheitert der Lauf als Tool-Fehler. `dataReady()` gehört in den Testkörper, nicht in `step()`.
Das Manifest schaltet den Daten-Modus mit `dataMode: false` je Szenario ab (Default `true`), die UI bietet "Nur Daten anlegen" dann nicht an und die API lehnt den Start mit `400` ab.
Die Ergebnisse liefert `GET /api/runs/<id>` als `results` und der Live-Strom als Ereignis `result`, die UI zeigt sie im Lauf. Ein Lauf im Daten-Modus trägt `dataMode: true`, ein automatisches Undo gibt es dort nie. Je Lauf sind höchstens 200 Ergebnisse mit je 500 Zeichen Name und Wert erlaubt.
Beispiele: `runtime/fixtures/data.spec.ts`, `runtime/fixtures/data-dummy-app.spec.ts`.

Basis-Image: `docker build -t basis:dev .`. Veröffentlichung per Pipeline (`.github/workflows/basis-image.yml`, Tag `v<version>`),
Paket-Image-Vorlage `example-package/Dockerfile`, Smoke-Test `scripts/smoke-package-image.sh`, Betrieb beim Kunden: `docs/betrieb.md`.

## Konfiguration

- Basic-Auth-Zugang (verpflichtend, sonst bricht der Start ab): `basicAuth` der Konfiguration mit `userRef` und `passwordRef`
  (Referenz auf Env oder Docker-Secret, siehe `docs/konfiguration.md`). Der Healthcheck `/q/health` braucht keine Zugangsdaten.
- Testpaket: Verzeichnis `basis.package.directory` (Env `BASIS_PACKAGE_DIRECTORY`, Default `/opt/package`).
  Ein ungültiges Manifest bricht den Start mit klarer Meldung ab. Pflichtfelder je Szenario: `id`, `title`,
  `path` (Bereich, Feature, Szenario), `text` (Markdown-Datei im Paket), optional `tags`, `timeLimitMinutes`, `status`, `textHash`,
  `reversibility` (`full`, `partial`, `none`, Default `none`) und `prerequisites`
  (`personas`: Namen, `masterData`: Namen, `database`: true/false). Bei `none` verlangt der Start in der UI eine
  Bestätigung, die API antwortet ohne `"confirmed": true` mit `409`. Vor dem Start des Testprozesses prüft das Backend
  Personas gegen `personas` und Stammdaten gegen `masterData` der Instanzkonfiguration. Fehlt etwas, endet der Lauf als
  Umgebungsfehler "Voraussetzung nicht erfüllt: …", ohne dass Daten angelegt werden. Szenarien mit `database: true` sind ohne
  `databaseAccess: true` in der Konfiguration "nicht verfügbar" (`GET /api/scenarios`: `available`, `unavailableReason`)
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
- Testnamen beschreiben das Verhalten (Sprache siehe `GLOSSARY.md`, "Sprache im Code"). Coverage: mindestens 80 % je Teilprojekt, erzwungen von der CI (`docs/coverage.md`).
