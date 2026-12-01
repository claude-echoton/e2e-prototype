# Namenstabelle: Deutsch zu Englisch (Oberfläche)

Grundlage der Umstellung auf Englisch im Code. Nutzersichtbare Texte (UI, Fehlermeldungen, Hinweise für Fachtester und Betreiber, Betriebsdoku) bleiben Deutsch. Diese Datei listet alles, was Teilprojekte, Betreiber oder Test-Autoren sehen (Phase A). Interna (private Methoden, Klassen, lokale Variablen, Kommentare, Testnamen) übersetzen die Teilprojekte selbst in Phase B (siehe unten), konsistent zum `GLOSSARY.md`.

## Konventionen

- Bezeichner in camelCase (Felder, Funktionen), PascalCase (Typen, Klassen), UPPER_SNAKE_CASE (Konstanten, Env-Variablen).
- YAML-/JSON-Schlüssel in camelCase. Enum-Werte in JSON/YAML/DB in lowercase kebab-case (`partial`, `undo-result`).
- REST-Pfade: lowercase kebab-case, englische Plurale (`/api/scenarios`).
- DB: snake_case, englische Tabellen- und Spaltennamen.
- Env-Variablen behalten das Präfix `BASIS_` (Produktname), Properties das Präfix `basis.` (Quarkus bildet `basis.data.path` auf `BASIS_DATA_PATH` ab).
- Das Versionsfeld `basis` in Ereignissen und Verträgen bleibt (`{"basis":1,...}`), ebenso `RUNTIME_VERSION`, `@basis/runtime`, `com.echoton.basis`.
- Nicht umbenannt, weil bereits englisch oder Fachdaten eines Testpakets: `id`, `name`, `text`, `tags`, `spec`, `runtime`, `status`, `released`, `draft`, `textHash`, `appUrl`, `idpUrl`, `allowlist`, `basicAuth`, `personas`, `supportEmail`, `handler`, `params`, `check`, `undo`, `dataReady`, `reportResult`, `registerUndo`, `loginPersona`. Die IDs und Titel der Beispiel-Szenarien (`antrag-anlegen`, Persona `antragsteller`) sind Testdaten und bleiben.

## Begriffe (Glossar)

| Deutsch | Englisch (Code) |
|---|---|
| Szenario | `scenario` |
| Szenariotext | `scenarioText` (Dateien in `texts/`) |
| Testpaket | `testPackage` (Manifest-Schlüssel und Pfade: `package`) |
| Lauf | `run` |
| Lauf-Protokoll | `runLog` (Tabelle `run_log`) |
| Daten-Modus | `dataMode` |
| Fehlerklasse | `errorClass` |
| Voraussetzung | `prerequisite` |
| Reversibilität | `reversibility` |
| Freigabe | `status` (`released`/`draft`) |
| Persona | `persona` |
| Instanz | `instance` |
| App under test | `appUnderTest` |
| Report | `report` |

## Manifest (`manifest.yaml`)

| Alt | Neu |
|---|---|
| `paket:` (`name`, `version`) | `package:` |
| `szenarien` | `scenarios` |
| `titel` | `title` |
| `pfad` | `path` |
| `zeitlimitMinuten` | `timeLimitMinutes` |
| `datenModus` | `dataMode` |
| `reversibilitaet` | `reversibility` |
| `reversibilitaet: vollstaendig` / `teilweise` / `nicht-moeglich` | `reversibility: full` / `partial` / `none` |
| `voraussetzungen` | `prerequisites` |
| `voraussetzungen.stammdaten` | `prerequisites.masterData` |
| `voraussetzungen.datenbank` | `prerequisites.database` |
| `voraussetzungen.personas` | `prerequisites.personas` |
| Verzeichnis `texte/` | `texts/` |

## Konfiguration (`config.yaml`)

| Alt | Neu |
|---|---|
| `basicAuth.benutzerRef` | `basicAuth.userRef` |
| `basicAuth.passwortRef` | `basicAuth.passwordRef` |
| `personas[].rolle` | `personas[].role` |
| `personas[].benutzername` | `personas[].username` |
| `personas[].passwortRef` | `personas[].passwordRef` |
| `retentionTage` | `retentionDays` |
| `szenarioZeitlimitMinuten` | `scenarioTimeLimitMinutes` |
| `draftSichtbar` | `draftVisible` |
| `artefakteAufzeichnen` | `recordArtifacts` |
| `stammdaten` | `masterData` |
| `datenbankZugang` | `databaseAccess` |

Secret-Dateien der Beispielkonfiguration: `basis-benutzer` zu `basis-user`, `basis-passwort` zu `basis-password`, `basic-benutzer` zu `basic-user`, `basic-passwort` zu `basic-password`. Env-Beispiel `BASIS_BENUTZER` zu `BASIS_USER`.

## Properties und Env-Variablen

| Alt | Neu |
|---|---|
| `basis.paket.verzeichnis` / `BASIS_PAKET_VERZEICHNIS` | `basis.package.directory` / `BASIS_PACKAGE_DIRECTORY` |
| `basis.daten.pfad` / `BASIS_DATEN_PFAD` | `basis.data.path` / `BASIS_DATA_PATH` |
| `basis.runner.befehl` / `BASIS_RUNNER_BEFEHL` | `basis.runner.command` / `BASIS_RUNNER_COMMAND` |
| `basis.lauf.zeitlimit-sekunden` | `basis.run.timeout-seconds` |
| `basis.lauf.nachfrist-sekunden` | `basis.run.grace-seconds` |
| `basis.undo.konfiguration` | `basis.undo.config` |
| `basis.config.path`, `basis.secrets.path`, `basis.runtime.package-json` | unverändert |

Env-Variablen des Kindprozesses (Backend setzt, Runtime liest):

| Alt | Neu |
|---|---|
| `BASIS_LAUF_ID` | `BASIS_RUN_ID` |
| `BASIS_LAUF_TOKEN` | `BASIS_RUN_TOKEN` |
| `BASIS_LAUF_PFAD` | `BASIS_RUN_PATH` |
| `BASIS_PAKET_PFAD` | `BASIS_PACKAGE_PATH` |
| `BASIS_SESSIONS_PFAD` | `BASIS_SESSIONS_PATH` |
| `BASIS_ARTEFAKTE` (`an`/`aus`) | `BASIS_ARTIFACTS` (`on`/`off`) |
| `BASIS_PERSONAS_DEKLARIERT` | `BASIS_PERSONAS_DECLARED` |
| `BASIS_DATEN_MODUS` (`1`) | `BASIS_DATA_MODE` (`1`) |
| `BASIS_UNDO_PROTOKOLL` | `BASIS_UNDO_RUN_LOG` (Datei `undo-run-log.json`) |
| `BASIS_LOOPBACK_URL`, `BASIS_APP_URL`, `BASIS_IDP_URL`, `BASIS_PERSONAS` | unverändert |

Verzeichnis der Playwright-Artefakte in `runs/<run-id>/`: `ergebnis/` zu `output/`.

## REST-API

| Alt | Neu |
|---|---|
| `/api/szenarien` | `/api/scenarios` |
| `/api/paket` | `/api/package` |
| `/api/konfiguration` | `/api/config` |
| `/api/laeufe` | `/api/runs` |
| `/api/laeufe/letzte` | `/api/runs/latest` |
| `/api/laeufe/historie` | `/api/runs/history` |
| `/api/laeufe/warteschlange` | `/api/runs/queue` |
| `/api/laeufe/offene-undo` | `/api/runs/open-undo` |
| `/api/laeufe/<id>` | `/api/runs/<id>` |
| `/api/laeufe/<id>/abbruch` | `/api/runs/<id>/abort` |
| `/api/laeufe/<id>/undo` | `/api/runs/<id>/undo` |
| `/api/laeufe/<id>/undo/verwerfen` | `/api/runs/<id>/undo/discard` |
| `/api/laeufe/<id>/protokoll` | `/api/runs/<id>/run-log` |
| `/api/laeufe/<id>/report` | `/api/runs/<id>/report` |
| `/api/laeufe/<id>/ereignisse` (SSE) | `/api/runs/<id>/events` |

### JSON-Felder

Start (`POST /api/runs`): `szenarioId` zu `scenarioId`, `datenModus` zu `dataMode`, `bestaetigt` zu `confirmed`, `name` bleibt.

Szenario (`GET /api/scenarios`): `titel` zu `title`, `pfad` zu `path`, `datenModus` zu `dataMode`, `reversibilitaet` zu `reversibility` (Werte `full`/`partial`/`none`), `voraussetzungen` zu `prerequisites` (`personas`, `masterData`, `database`), `verfuegbar` zu `available`, `nichtVerfuegbarGrund` zu `unavailableReason`, `veraltet` zu `outdated`.

Paket (`GET /api/package`): `warnungen` zu `warnings`, sonst unverändert (`name`, `version`, `runtime`, `runtimeVersion`).

Konfiguration (`GET /api/config`): `personas[].rolle` zu `role`, `personas[].benutzername` zu `username`, `retentionTage` zu `retentionDays`, `szenarioZeitlimitMinuten` zu `scenarioTimeLimitMinutes`, `draftSichtbar` zu `draftVisible`.

Lauf: `szenarioId` zu `scenarioId`, `szenarioVersion` zu `scenarioVersion`, `paketVersion` zu `packageVersion`, `datenModus` zu `dataMode`, `fehlerklasse` zu `errorClass`, `fehlermeldung` zu `errorMessage`, `angelegtAm` zu `createdAt`, `gestartetAm` zu `startedAt`, `beendetAm` zu `finishedAt`, `modus` zu `mode`, `undoVon` zu `undoOf`.

Lauf-Ansicht (`GET /api/runs/<id>`): `lauf` zu `run`, `schritte` zu `steps` (`zeit` zu `time`, `dauerMs` zu `durationMs`), `ergebnisse` zu `results` (`art` zu `kind`, `wert` zu `value`).

Warteschlange: `aktuell` zu `current`, `wartend` zu `waiting`. Offene Undos: `lauf` zu `run`, `offen` zu `open`. Verwerfen: `verworfen` zu `discarded`.

Lauf-Protokoll-Eintrag (`GET /api/runs/<id>/run-log`): `zeit` zu `time`, `typ` zu `objectType`, `meldung` zu `message`.

### Enum-Werte

| Feld | Alt | Neu |
|---|---|---|
| Lauf-`status` | `wartend`, `laeuft`, `bestanden`, `fehlgeschlagen` | `waiting`, `running`, `passed`, `failed` |
| `errorClass` | `assertion`, `umgebung`, `tool`, `abbruch` | `assertion`, `environment`, `tool`, `abort` |
| `mode` | `lauf`, `undo` | `run`, `undo` |
| Protokoll-`status` | `offen`, `zurueckgebaut`, `uebersprungen`, `fehlgeschlagen`, `verworfen` | `open`, `reverted`, `skipped`, `failed`, `discarded` |
| Ergebnis-`kind` | `id`, `login`, `link` | unverändert |

## SSE-Ereignisse, Reporter und Loopback

Ereignistypen (Feld `typ` zu `type`): `start` (unverändert), `schritt` zu `step`, `log`, `ende` zu `end`, `ergebnis` zu `result`, `undo`, `undo-ergebnis` zu `undo-result`, `status`.

| Alt | Neu |
|---|---|
| `schritt.status`: `gestartet`, `ok`, `fehler` | `step.status`: `started`, `ok`, `error` |
| `schritt.dauerMs` | `step.durationMs` |
| `log.quelle` | `log.source` |
| `ende.status`: `bestanden`, `fehlgeschlagen` | `end.status`: `passed`, `failed` |
| `ende.fehler.klasse`, `ende.fehler.nachricht` | `end.error.errorClass`, `end.error.message` |
| `ergebnis.art`, `.wert` | `result.kind`, `.value` |
| `undo-ergebnis.objektTyp`, `.meldung` | `undo-result.objectType`, `.message` |
| `undo-ergebnis.status`: `zurueckgebaut`, `uebersprungen`, `fehlgeschlagen` | `reverted`, `skipped`, `failed` |
| `undo.objektTyp` | `undo.objectType` |
| `status.fehlerklasse`, `.fehlermeldung` | `status.errorClass`, `.errorMessage` |

Loopback (Backend lauscht, Runtime ruft): `POST /intern/laeufe/<run-id>/ereignisse` zu `POST /internal/runs/<run-id>/events`, `POST /intern/laeufe/<run-id>/undo` zu `POST /internal/runs/<run-id>/undo`. Body des Undo-Eintrags: `typ` zu `objectType`.

Verträge `contract/v1/*`: Dateien unverändert benannt, Inhalt nach den Feldern oben.

## Report-ZIP

| Alt | Neu |
|---|---|
| `bericht.json` | `report.json` (`laufId` zu `runId`, `szenarioId` zu `scenarioId`, `szenarioTitel` zu `scenarioTitle`, `szenarioVersion` zu `scenarioVersion`, `paketVersion` zu `packageVersion`, `gestartetVon` zu `startedBy`, `fehlerklasse` zu `errorClass`, `fehlermeldung` zu `errorMessage`, `angelegtAm` zu `createdAt`, `gestartetAm` zu `startedAt`, `beendetAm` zu `finishedAt`) |
| `schritte.txt` | `steps.txt` |
| `logs.txt` | `logs.txt` |
| `umgebung.json` | `environment.json` (`erzeugtAm` zu `generatedAt`, `paketName` zu `packageName`, `paketVersion` zu `packageVersion`, `szenarioZeitlimitMinuten` zu `scenarioTimeLimitMinutes`, `artefakteAufzeichnen` zu `recordArtifacts`, `betriebssystem` zu `operatingSystem`) |
| `screenshots/`, `trace/` | unverändert |

## DB-Schema (Flyway, V1 bis V6 in place umgeschrieben)

Es gibt keine Veröffentlichung, deshalb ersetzen die neuen Migrationen die alten ohne Rename-Migration. Dateien: `V1__run.sql`, `V2__run_log.sql`, `V3__run_scenario_version.sql`, `V4__run_data_mode.sql`, `V5__undo_run.sql`, `V6__run_abort_class.sql`.

| Alt | Neu |
|---|---|
| Tabelle `lauf` | `run` |
| `szenario_id`, `szenario_version`, `paket_version`, `daten_modus` | `scenario_id`, `scenario_version`, `package_version`, `data_mode` |
| `fehlerklasse`, `fehlermeldung` | `error_class`, `error_message` |
| `angelegt_am`, `gestartet_am`, `beendet_am` | `created_at`, `started_at`, `finished_at` |
| `modus`, `undo_von` | `mode`, `undo_of` |
| Tabelle `lauf_ereignis` (`lauf_id`, `zeit`, `typ`, `daten`) | `run_event` (`run_id`, `time`, `type`, `data`) |
| Tabelle `lauf_undo` | `run_log` (`run_id`, `time`, `object_type`, `object_id`, `handler`, `params`, `status`, `message`, `resolved_at`) |
| `lauf_undo.erledigt_am` | `run_log.resolved_at` |
| Index `lauf_angelegt` | `run_created_at` |
| Werte: Status, Modus, Fehlerklasse, Protokoll-Status | wie bei den Enum-Werten oben |

## Runtime-Symbole (`@basis/runtime`)

| Alt | Neu |
|---|---|
| `anmelden` | `signIn` |
| `schritt` | `step` |
| `personas(browser, [...])`, `Personas` | unverändert |
| `Personas.als(persona, aktion)` | `Personas.as(persona, action)` |
| `stelleSitzungSicher` | `ensureSession` |
| `PersonaLoginOptionen` (`benutzername`, `passwort`, `sessionPfad`) | `PersonaLoginOptions` (`username`, `password`, `sessionPath`) |
| `Sitzung` (`sessionPfad`, `neuAngemeldet`) | `Session` (`sessionPath`, `newlySignedIn`) |
| `laufKonfiguration` | `runConfig` |
| `LaufKonfiguration` (`laufId`, `deklariertePersonas`, `sessionsPfad`, `laufPfad`) | `RunConfig` (`runId`, `declaredPersonas`, `sessionsPath`, `runPath`) |
| `PersonaKonfig` (`rolle`, `benutzername`, `passwort`) | `PersonaConfig` (`role`, `username`, `password`) |
| `meldeAnBackend` | `reportToBackend` |
| `UndoEintrag` (`typ`) | `UndoEntry` (`objectType`) |
| `UndoKontext` (`typ`, `als`) | `UndoContext` (`objectType`, `as`) |
| `CheckErgebnis` (`hinweis`) | `CheckResult` (`hint`) |
| `UndoProtokollEintrag` (`typ`) | `UndoRunLogEntry` (`objectType`) |
| `UndoStatus` (`zurueckgebaut`, `uebersprungen`, `fehlgeschlagen`) | `UndoStatus` (`reverted`, `skipped`, `failed`) |
| `Ergebnis`, `ErgebnisArt` (`art`, `wert`) | `ReportedResult`, `ResultKind` (`kind`, `value`) |
| `UmgebungsFehler` | `EnvironmentError` |
| `klassifiziereFehler` | `classifyError` |
| `EREIGNIS_VERSION` | `EVENT_VERSION` |
| `Ereignis` | `RunEvent` |
| `Fehlerklasse` | `ErrorClass` |
| `dataReady`, `reportResult`, `registerUndo`, `loginPersona`, `test`, `expect`, `RUNTIME_VERSION` | unverändert |
| Undo-Handler `check(kontext)`, `undo(kontext)` | `check(context)`, `undo(context)` |

## Dateien und Pfade

| Alt | Neu |
|---|---|
| `scripts/smoke-paket-image.sh` | `scripts/smoke-package-image.sh` |
| `backend/src/test/resources/testpaket/` (`texte/`) | `backend/src/test/resources/test-package/` (`texts/`) |
| Testpaket-Verzeichnis im Image | `/opt/package` (unverändert) |

## Phase B

Die Teilprojekte übersetzen ihre Interna (Java-Klassen und -Pakete wie `lauf`, `paket`, `Lauf`, `LaufStatus`, Enum-Konstanten, Frontend-Komponenten und -Dateien, Runtime-Dateinamen, Testnamen, Kommentare) nach dem Glossar. In Phase A bleiben Java-Klassen, Enum-Konstanten, Pakete und Dateinamen im Backend sowie Dateinamen und Komponenten im Frontend unverändert, nur die Oberfläche ist umgestellt.
