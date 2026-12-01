# Coverage-Gate

Jedes Teilprojekt muss mindestens 80 % Zeilenabdeckung erreichen. Darunter schlägt der Build fehl.

| Teilprojekt | Werkzeug | Konfiguration | Lokal prüfen |
|---|---|---|---|
| Backend | JaCoCo (`check` in Phase `verify`) | `backend/pom.xml`, Execution `coverage-gate` | `cd backend && mvn verify` |
| Runtime-Bibliothek | c8 | `runtime/package.json`, Skript `test` (`--check-coverage --lines=80`) | `cd runtime && npm run verify` |
| Frontend | Angular `unit-test` (Vitest) | `frontend/angular.json`, `test.options.coverageThresholds` | `cd frontend && npm run verify` |

Die lokalen Aufrufe sind dieselben wie in der CI (`.github/workflows/coverage.yml`, ein Job je Teilprojekt).

## Ausgabe der Werte

- Frontend und Runtime drucken die Coverage-Tabelle auf die Konsole. Bei Unterschreitung nennt das Werkzeug die verletzte Schwelle.
- Backend: JaCoCo meldet nur eine Unterschreitung (`Rule violated … covered ratio is 0.xx`). Die CI gibt den Wert zusätzlich als Schritt `Wert ausgeben` aus, auch bei Fehlschlag. Lokal: `backend/target/jacoco-report/index.html`.

## Bewusste Entscheidungen

- Gemessen wird die Zeilenabdeckung. Die Zweigabdeckung ist nicht Teil des Gates (Backend aktuell ca. 64 %).
- Die Schwelle gilt je Teilprojekt, nicht übergreifend.
