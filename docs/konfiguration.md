# Konfiguration einer Instanz

Die Instanz liest `/config/config.yaml` (schreibgeschützt gemountet; Pfad per `basis.config.path` bzw. `BASIS_CONFIG_PATH`). Die Schlüssel sind Englisch (frühere deutsche Namen: `docs/naming-map.md`).
Secrets stehen nie in der YAML, nur Referenzen: `env:NAME` (Umgebungsvariable) oder `secret:NAME` (Datei `/run/secrets/NAME`,
Pfad per `basis.secrets.path`).

```yaml
appUrl: https://app.kunde.example/portal      # Pflicht
idpUrl: https://idp.kunde.example/realms/kunde # Pflicht
allowlist:                                     # Pflicht: erlaubte Ziel-URLs für App und IdP
  - https://app.kunde.example
  - https://idp.kunde.example/realms/kunde
basicAuth:                                     # Pflicht: gemeinsamer Zugang zum Tool
  userRef: env:BASIS_USER
  passwordRef: secret:basis-password
personas:                                      # optional, Passwort nur per Referenz
  - name: antragsteller
    role: Antragsteller
    username: a.muster
    passwordRef: secret:persona-antragsteller
retentionDays: 30                              # Default 30
scenarioTimeLimitMinutes: 10                   # Default 10
draftVisible: false                            # Default false: draft-Szenarien des Pakets sind weder sichtbar noch startbar
recordArtifacts: true                          # Default true: Screenshots und Trace bei Fehlschlag
supportEmail: support@echoton.example          # optional: Empfänger im mailto-Link des Fehlerreports
masterData: [kundenstamm]                      # optional: Stammdaten der Umgebung, die der Kunde bestätigt (Voraussetzungs-Check)
databaseAccess: false                          # Default false: Szenarien mit DB-Voraussetzung sind sonst nicht verfügbar
```

Personas, die ein Szenario im Code anfordert (`personas(browser, [...])`, `signIn(...)`), müssen im Manifest unter
`prerequisites.personas` stehen. Fordert ein Szenario eine nicht deklarierte Persona an, endet der Lauf vor dem Login als
Umgebungsfehler "Voraussetzung nicht erfüllt: Persona <name> nicht im Manifest deklariert". Das Backend gibt der Runtime die
deklarierten Namen in `BASIS_PERSONAS_DECLARED`; ohne diese Variable (Undo-Lauf) entfällt die Prüfung. Ein Szenario ohne `prerequisites.personas` darf daher keine Persona anfordern.

Die Allowlist-Einträge vergleichen Schema, Host und Port. Ein Eintrag mit Pfad erlaubt nur diesen Pfad und darunterliegende.
`appUrl` und `idpUrl` müssen darin liegen, sonst startet das Tool nicht. Alle Verstöße stehen gesammelt in der Fehlermeldung
beim Start (stdout). URLs dürfen keine Zugangsdaten, Query, Fragment oder `..`/kodierte Pfadsegmente enthalten. Healthcheck: `/q/health`. Nicht-geheime Sicht: `GET /api/config`.

## Betriebs-Properties (Env)

- `BASIS_DATA_PATH` (`basis.data.path`, Default `/data`): Volume mit `db.sqlite`, `runs/` und `sessions/`.
- `BASIS_RUNNER_COMMAND` (`basis.runner.command`): Befehl des Kindprozesses, nur für Tests oder Sonderfälle zu ändern.
- Ein Szenario kann im Manifest mit `timeLimitMinutes` ein eigenes Zeitlimit setzen, sonst gilt `scenarioTimeLimitMinutes`.
- `basis.run.timeout-seconds` überschreibt beide (Tests), `basis.run.grace-seconds` ist die Nachfrist vor dem Beenden des Prozessbaums (Default 15).

## Fehlerreport

Bei einem fehlgeschlagenen Lauf lädt der Fachtester `GET /api/runs/<id>/report` als ZIP und öffnet einen `mailto:`-Link mit
Betreff und Text (Empfänger: `supportEmail`, ohne Angabe bleibt er leer). Das ZIP enthält `report.json` (Szenario-ID,
Szenariotext-Version als Kurzhash, Paketversion, Fehlerklasse und -meldung), `steps.txt`, `logs.txt`, `environment.json` sowie
`screenshots/` und `trace/`. Passwörter der Personas und der Basic-Auth-Zugang (auch als Base64-, URL- oder JSON-Schreibweise)
sind in allen Texten und im Trace maskiert (`***`), `storageState`-Dateien liegen nie darin. Fachliche Daten, Session-Cookies und
Tokens im Trace werden nicht maskiert, die UI weist vor dem Download darauf hin.

`recordArtifacts: false` schaltet Screenshots und Trace ab. Sonst entstehen sie nur bei Fehlschlag (siehe `runtime/src/playwright.config.ts`, Schalter `BASIS_ARTIFACTS`).
Diese Konfiguration ersetzt eine eigene `playwright.config.*` des Testpakets.
