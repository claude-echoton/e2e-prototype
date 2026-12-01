# Basis für fachliche Tests

Monorepo der Basis (siehe `docs/requirements.md`, `GLOSSARY.md`, `docs/adr/`).

| Teil | Pfad | Bauen und testen (je ein Aufruf) | Coverage |
|---|---|---|---|
| Backend (Quarkus, Maven) | `backend/` | `mvn verify` | `backend/target/jacoco-report/index.html` |
| Frontend (Angular) | `frontend/` | `npm run verify` (nach `npm ci`) | Konsole, `frontend/coverage/` |
| Runtime-Bibliothek | `runtime/` | `npm run verify` (nach `npm ci`) | Konsole (c8), `runtime/coverage/` |
| Beispielpaket | `example-package/` | leeres `manifest.yaml` | |
| Dummy-App (Testhilfe) | `dummy-app/` | startet über `runtime/tests/support/umgebung.ts` | |

Die Runtime-Tests brauchen Docker (Keycloak als Testcontainer) und Chromium (`./node_modules/.bin/playwright install chromium`).

Konfiguration einer Instanz: `docs/konfiguration.md`.

Basis-Image: `docker build -t basis:dev .`

## Test-Konventionen (TDD)

- **API-Seam** (primär): Black-Box gegen die HTTP-API, nur beobachtbares Verhalten. Das Beispiel läuft als
  `@QuarkusTest` im Prozess, spätere Container-Tests folgen derselben Konvention. Beispiel: `backend/src/test/java/com/echoton/basis/status/StatusApiTest.java`.
- **Modul-Seam**: schneller Test an der öffentlichen Schnittstelle eines Moduls, nie interne Aufrufe.
  Beispiele: `BasisStatusTest.java` (`@QuarkusTest`), `runtime/tests/version.spec.ts`,
  `frontend/src/app/app.spec.ts`.
- **Seam gegen Dummy-App**: Persona-Login über die echte OIDC-Maske, Keycloak als Testcontainer.
  Beispiel: `runtime/tests/persona-login.spec.ts`.
- Testnamen beschreiben das Verhalten auf Deutsch. Zielwert Coverage: 80 % je Teilprojekt, das Gate folgt in der CI.
