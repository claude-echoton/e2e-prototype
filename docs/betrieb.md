# Betrieb beim Kunden

Das Tool läuft als ein Container aus dem Projektpaket-Image (Basis plus Testpaket). Zustand liegt nur im Volume.

## Image

- Die Basis veröffentlicht die Pipeline `.github/workflows/basis-image.yml` als `ghcr.io/claude-echoton/e2e-prototype/basis:<version>`. Ein Tag `v<version>` löst Build und Push aus.
- Ein Projekt baut sein Paket-Image per `FROM` auf einer festen Basis-Version. Vorlage: `example-package/Dockerfile`
  (`docker build --build-arg BASIS_IMAGE=<registry>/basis:<version> -t <projekt>:<paket-version> .`).
  Zusätzliche npm-Abhängigkeiten werden beim Image-Build installiert, nie beim Kunden.
- Der Kunde braucht keinen Internetzugang zur Laufzeit. Das Image kommt per Registry-Mirror oder `docker save`/`docker load`.

## Start

```sh
docker run -d --name basis -p 127.0.0.1:8080:8080 \
  -v basis-data:/data \
  -v /srv/basis/config:/config:ro \
  -v /srv/basis/secrets:/run/secrets:ro \
  <projekt>:<paket-version>
```

## TLS

Das Tool spricht nur HTTP (Port 8080) und darf nicht ohne TLS erreichbar sein, denn Basic Auth überträgt Zugangsdaten im Klartext.
Der Betreiber stellt TLS vor dem Container sicher (Reverse Proxy oder Ingress). Den Container nur an `127.0.0.1` oder ein internes Netz binden.
Der Proxy muss den SSE-Strom `GET /api/runs/<id>/events` ohne Puffern durchreichen (bei nginx `proxy_buffering off`)
und `/q/health` weiterleiten dürfen.

## Volumes

| Pfad | Zugriff | Inhalt |
|---|---|---|
| `/data` | lesen und schreiben | `db.sqlite`, `runs/<run-id>/`, `sessions/` (Sessions der Personas, nur für den Container-Benutzer lesbar) |
| `/config` | schreibgeschützt | `config.yaml` |
| `/run/secrets` | schreibgeschützt | Secret-Dateien (optional) |

- `/data` gehört dem Container-Benutzer `pwuser` (UID 1000). Bei einem Bind-Mount muss das Host-Verzeichnis für ihn schreibbar sein.
- `/data` sichern, wenn die Historie erhalten bleiben soll. Offene Undo-Einträge liegen dort und bleiben nach einem Update ausführbar.
- Die Aufbewahrung ist in der Konfiguration einstellbar (`retentionDays`, Default 30). Danach werden beendete Läufe samt Dateien gelöscht, Läufe mit offenen Undo-Einträgen bleiben.

## Konfiguration und Secrets

Alles Nicht-Geheime steht in `/config/config.yaml` (Felder, Allowlist und Validierung: `docs/konfiguration.md`).
Der Start bricht mit klarer Meldung auf stdout ab, wenn etwas fehlt oder die Allowlist verletzt ist (`docker logs`).

Geheimnisse (Basic-Auth-Zugang, Persona-Passwörter) stehen nie in der YAML, nur als Referenz:

- `env:NAME`: Umgebungsvariable (`docker run -e NAME=...`).
- `secret:NAME`: Datei `/run/secrets/NAME` (Docker-Secret oder gemountetes Verzeichnis).

Secrets nicht ins Image bauen und nicht in Reports oder Logs ablegen.

## Voraussetzungen der App under test

Der Betreiber stellt sicher, dass die Umgebung diese Punkte erfüllt, bevor das Tool Läufe startet:

- **IdP ist Keycloak mit der Standard-Login-Maske.** Die Runtime füllt `#username` und `#password` und klickt `#kc-login` (`runtime/src/persona.ts`). Ein angepasstes Theme mit anderen Element-IDs oder ein anderer IdP lässt den Login als Umgebungsfehler scheitern.
- **`appUrl` löst den Login aus.** Der Aufruf leitet ohne Session zum IdP um und nach der Anmeldung zurück auf dieselbe Origin wie `appUrl`.
- **Gültige Sessions bleiben ohne Umleitung.** Sonst meldet die Runtime die Personas bei jedem Lauf neu an.
- **Konten ohne MFA, Captcha und Zustimmungsseiten.** Der Kunde stellt die Konten der Personas bereit und hält sie gültig (Passwort, Rollen).
- **Stammdaten stehen.** Was ein Szenario unter `prerequisites.masterData` deklariert, bestätigt der Betreiber in `masterData` der Konfiguration.
- **Netz:** Der Container erreicht `appUrl` und `idpUrl` (beide in der Allowlist), einen Internetzugang braucht er nicht.

## Healthcheck

`GET /q/health` ohne Zugangsdaten, Antwort `UP` oder `DOWN`. Das Image bringt einen `HEALTHCHECK` mit (alle 30 s, 20 s Startfrist):
`docker inspect -f '{{.State.Health.Status}}' basis`. Ein Container, der nach dem Start nicht healthy wird, hat meist eine
ungültige Konfiguration, Details stehen in `docker logs basis`.

## Image-Update

1. Neues Paket-Image `<projekt>:<neue-version>` beziehen.
2. Container ersetzen, Volumes unverändert wieder mounten (`docker rm` des alten, `docker run` mit neuem Tag).
   Die Datenbank-Migrationen laufen beim Start automatisch (Flyway), Konfiguration und Secrets bleiben gleich.
3. Healthcheck abwarten. Bei Fehlern mit dem vorherigen Tag zurückgehen; vorher `/data` sichern, weil Migrationen nicht rückwärts laufen.

Beim Start prüft das Tool das neue Paket:

- Passt die `runtime`-Spanne im Manifest nicht zur Runtime der Basis, bricht der Start mit "Testpaket inkompatibel" ab (`docker logs`).
  Ein Major-Wechsel der Runtime braucht ein neues Paket.
- Hat sich ein Szenariotext gegenüber dem `textHash` im Manifest geändert, zeigt die UI "Code veraltet" am Szenario.
- Fehlt ein Undo-Handler, den offene Undo-Einträge referenzieren (entfernt oder umbenannt), warnt das Tool im Log und mit einem Hinweis in der UI.
  Handler eines Pakets deshalb nicht entfernen, solange offene Protokolle sie brauchen; sonst die Einträge bewusst verwerfen.
- Offene Undo-Einträge bleiben nach dem Update ausführbar, solange ihr Handler im neuen Paket liegt.

Während eines laufenden Szenarios nicht aktualisieren: Der Lauf bricht beim Stoppen ab und zählt als Fehlschlag.

## Hinweis zur Umstellung auf englische Namen

Die Flyway-Migrationen V1 bis V6 wurden in place umgeschrieben (Tabellen `run`, `run_event`, `run_log`), weil es noch keine Veröffentlichung gibt. Eine lokale oder Test-Instanz mit einer älteren `db.sqlite` startet nicht (Flyway-Validierung): das Volume `/data` vorher löschen.
