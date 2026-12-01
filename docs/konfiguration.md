# Konfiguration einer Instanz

Die Instanz liest `/config/config.yaml` (schreibgeschützt gemountet; Pfad per `basis.config.path` bzw. `BASIS_CONFIG_PATH`).
Secrets stehen nie in der YAML, nur Referenzen: `env:NAME` (Umgebungsvariable) oder `secret:NAME` (Datei `/run/secrets/NAME`,
Pfad per `basis.secrets.path`).

```yaml
appUrl: https://app.kunde.example/portal      # Pflicht
idpUrl: https://idp.kunde.example/realms/kunde # Pflicht
allowlist:                                     # Pflicht: erlaubte Ziel-URLs für App und IdP
  - https://app.kunde.example
  - https://idp.kunde.example/realms/kunde
basicAuth:                                     # Pflicht: gemeinsamer Zugang zum Tool
  benutzerRef: env:BASIS_BENUTZER
  passwortRef: secret:basis-passwort
personas:                                      # optional, Passwort nur per Referenz
  - name: antragsteller
    rolle: Antragsteller
    benutzername: a.muster
    passwortRef: secret:persona-antragsteller
retentionTage: 30                              # Default 30
szenarioZeitlimitMinuten: 10                   # Default 10
draftSichtbar: false                           # Default false
```

Die Allowlist-Einträge vergleichen Schema, Host und Port. Ein Eintrag mit Pfad erlaubt nur diesen Pfad und darunterliegende.
`appUrl` und `idpUrl` müssen darin liegen, sonst startet das Tool nicht. Alle Verstöße stehen gesammelt in der Fehlermeldung
beim Start (stdout). URLs dürfen keine Zugangsdaten, Query, Fragment oder `..`/kodierte Pfadsegmente enthalten. Healthcheck: `/q/health`. Nicht-geheime Sicht: `GET /api/konfiguration`.

## Betriebs-Properties (Env)

- `BASIS_DATEN_PFAD` (`basis.daten.pfad`, Default `/data`): Volume mit `db.sqlite`, `runs/` und `sessions/`.
- `BASIS_RUNNER_BEFEHL` (`basis.runner.befehl`): Befehl des Kindprozesses, nur für Tests oder Sonderfälle zu ändern.
- Ein Szenario kann im Manifest mit `zeitlimitMinuten` ein eigenes Zeitlimit setzen, sonst gilt `szenarioZeitlimitMinuten`.
- `basis.lauf.zeitlimit-sekunden` überschreibt beide (Tests).
