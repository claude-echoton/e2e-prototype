# Coverage-Gate

Jedes Teilprojekt muss mindestens 80 % Zeilenabdeckung erreichen. Darunter schlägt der Build fehl.

| Teilprojekt | Werkzeug | Konfiguration | Lokal prüfen |
|---|---|---|---|
| Backend | JaCoCo (`check` in Phase `verify`) | `backend/pom.xml`, Execution `coverage-gate` | `cd backend && mvn verify` |
| Runtime-Bibliothek | c8 | `runtime/package.json`, Skript `test` | `cd runtime && npm run verify` |
| Frontend | Angular `unit-test` (Vitest) | `frontend/angular.json`, `test.options.coverageThresholds` | `cd frontend && npm run verify` |

Die CI (`.github/workflows/coverage.yml`) führt dieselben Aufrufe aus.

## Ausgabe der Werte

- Frontend und Runtime drucken die Coverage-Tabelle auf die Konsole.
- Backend: JaCoCo meldet nur eine Unterschreitung (`Rule violated … covered ratio is 0.xx`). Die CI gibt den Wert zusätzlich als Schritt `Wert ausgeben` aus, auch bei Fehlschlag, und bricht ab, wenn die Messdaten fehlen (JaCoCo würde das Gate sonst überspringen). Lokal: `backend/target/jacoco-report/index.html`.

## Hinweise

- Gemessen wird die Zeilenabdeckung. Die Zweigabdeckung ist nicht Teil des Gates.
