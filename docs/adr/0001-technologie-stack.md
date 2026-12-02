# 0001: Technologie-Stack

Status: akzeptiert (2026-12-01)

## Kontext

Das Tool läuft als Container beim Kunden, ohne Internetzugang, und führt per LLM erzeugte UI-Tests aus. Die Basis ist projektneutral, Projektspezifisches kommt als Testpaket. Anforderungen: `docs/requirements.md`.

## Entscheidung

- **Backend:** Quarkus (JVM-Modus, kein Native-Image), Java 21, Maven. Basic Auth über Quarkus, TLS terminiert beim Kunden (Reverse Proxy oder Ingress).
- **Frontend:** Angular, eingebunden über Quinoa. Live-Fortschritt per Server-Sent Events.
- **Persistenz:** SQLite im Volume für Historie, Lauf-Protokolle und Metadaten, Migrationen per Flyway. Reports, Traces und Screenshots als Dateien. Kein PostgreSQL, damit ein Container reicht.
- **Testpakete:** TypeScript mit Playwright Test. Quarkus startet pro Lauf einen Kindprozess.
  - Schritte und Status meldet ein eigener Reporter als JSON-Zeilen auf stdout.
  - `registerUndo` ruft einen Loopback-REST-Endpunkt von Quarkus auf, mit Token pro Lauf. Der Aufruf kehrt erst nach dem Schreiben in SQLite zurück (Write-ahead).
  - Abbruch und Zeitlimit beenden den Prozess.
- **Runtime-Bibliothek:** `@<basis>/runtime` (npm) im Basis-Image vorinstalliert. Sie enthält `registerUndo`, `dataReady`, `reportResult`, den Persona-Login mit `storageState`, Konfigurationszugriff und den Reporter. Das Manifest eines Pakets nennt die kompatible Runtime-Versionsspanne.
- **Daten-Modus:** Das Backend setzt für den Lauf `BASIS_DATA_MODE=1`. `dataReady()` beendet den Test dann als übersprungen mit einer Marke, der Reporter meldet daraus `passed`. `reportResult` sendet das Ereignis `result` über den Loopback.
- **Image:** Offizielles Playwright-Image (Node, Chromium) plus JRE 21 und Quarkus fast-jar. Pakete werden beim Image-Build installiert, nie beim Kunden.
- **Repo:** Monorepo der Basis mit `backend/`, `frontend/`, `runtime/`, `example-package/`. Projektpakete liegen in eigenen Repos und bauen per `FROM` auf dem veröffentlichten Basis-Image.
- **Tests der Basis:** `@QuarkusTest` fürs Backend, Playwright Test für die Runtime. Ende-zu-Ende gegen eine Dummy-App mit Keycloak als Testcontainer.

## Begründung

- TypeScript: Playwright-Referenzimplementierung mit dem Test-Runner, die beste LLM-Qualität und kein Kompilierschritt für Pakete. Der Kindprozess macht Abbruch robust.
- SQLite: Es gibt nur einen Schreiber und einen Lauf zugleich. Ein Container weniger beim Kunden.
- Quarkus und Angular: Teamstandard und Vorgabe.

## Konsequenzen

- Zwei Laufzeiten im Image (JVM und Node). Das Image ist größer, die Playwright-Basis bringt Node ohnehin mit.
- Die Kommunikation zwischen Backend und Testprozess ist eine feste Schnittstelle (Reporter-Format, Undo-Endpunkt). Sie ist versioniert mit der Runtime.
- Der Undo-Mechanismus muss Daten statt Code speichern, siehe ADR 0002.
- Native-Image ist ausgeschlossen.

## Schnittstelle Backend und Runtime (Version 1)

Festgelegt mit Ticket #5, getestet über `contract/v1/` (beide Seiten lesen dieselben Dateien).

- **Ereignisformat:** JSON-Objekte mit `"basis": 1` (Version) und `type`. Typen: `start`, `step` (`name`, `status`: `started|ok|error`, `durationMs`),
  `log` (`source`, `text`) und `end` (`status`: `passed|failed`, bei Fehlschlag `error.errorClass`: `assertion|environment|tool` und `error.message`).
  Das Backend ergänzt `status`-Ereignisse (`waiting|running|passed|failed`) und stempelt die Zeit selbst.
- **Reporter:** `@basis/runtime/reporter` schreibt je Ereignis eine JSON-Zeile auf stdout. Zeilen ohne `basis` (freie Ausgaben) und stderr werden als `log` gespeichert.
  Eine andere `basis`-Version oder ein unbekannter Typ verletzt die Schnittstelle: Der Lauf endet als Tool-/Testfehler.
- **Fehlerklasse:** Die Runtime klassifiziert (`classifyError`). Fehlt das `end`-Ereignis, entscheidet das Backend: Zeitlimit ist ein Umgebungsfehler, ein Prozessende ohne Ergebnis ein Tool-/Testfehler. Ein Abbruch durch den Nutzer ist die eigene Klasse `abort`; sie entsteht nur im Backend. Hat die Runtime trotz Abbruch ein `end`-Ereignis gemeldet, zählt dieses statt `abort`, und der Exit-Code wird ignoriert; Zeitlimit und Protokollverletzung gehen dem `end`-Ereignis weiterhin vor.
- **Kindprozess:** `basis.runner.command` (Default: Playwright-CLI mit dem Reporter), angehängt werden `--workers=1`, `--timeout`, `--output` und der `spec`-Pfad aus dem Manifest, Arbeitsverzeichnis ist das Paket.
  Umgebung (nur eine Allowlist der Basis-Umgebung plus): `BASIS_RUN_ID`, `BASIS_RUN_TOKEN`, `BASIS_LOOPBACK_URL`, `BASIS_APP_URL`, `BASIS_IDP_URL`, `BASIS_PERSONAS` (JSON, enthält Passwörter), `BASIS_PERSONAS_DECLARED` (JSON-Liste der Manifest-Personas, nur bei Szenario-Läufen), `BASIS_SESSIONS_PATH`, `BASIS_RUN_PATH`, `BASIS_PACKAGE_PATH`, `BASIS_ARTIFACTS` (`on|off`), `BASIS_DATA_MODE`.
- **Loopback-Endpunkt:** `POST /internal/runs/<run-id>/events` mit `Authorization: Bearer <token>` und einem Ereignis als Body, Antwort `204`.
  Er umgeht Basic Auth, nimmt nur Aufrufer von Loopback an und nur das Token des gerade laufenden Laufs (zufällig je Lauf, nur im Speicher, nach dem Lauf ungültig). `end` nimmt er nicht an.
- **Undo-Endpunkt:** `POST /internal/runs/<run-id>/undo` mit gleichem Schutz. Body `{basis, objectType, id, handler, params}`, Antwort `204` erst nach dem Commit in `run_log` (SQLite). Bodys sind auf 1 MB begrenzt (`413`).
- **Warteschlange und Zeitlimit:** Ein Lauf zugleich, weitere warten in Eingangsreihenfolge. Das Zeitlimit (`timeLimitMinutes` des Szenarios, sonst `scenarioTimeLimitMinutes`) gilt als `--timeout` des Tests, das Backend beendet den Prozessbaum 15 Sekunden später.
