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
