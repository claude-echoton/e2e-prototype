# Testpaket entwickeln

Leser: ein LLM, das aus einem Szenariotext den Code eines Testpakets erzeugt, und der Mensch, der ihn prüft.
Dieses Dokument reicht zum Schreiben und für die erste Prüfung. Tiefenreferenz nur bei Bedarf: `README.md` (Läufe, Undo-Protokoll, API), `docs/konfiguration.md` (Instanz).

## Manifest

```yaml
package: { name: <name>, version: <semver> }
runtime: ">=0.1.0 <1.0.0"     # SemVer-Spanne, Pflicht
scenarios: [ ... ]
```

| Feld je Szenario | Pflicht | Bedeutung |
|---|---|---|
| `id`, `title` | ja | Kennung (kebab-case) und Anzeigename |
| `path` | ja | Liste Bereich, Feature, Szenario |
| `text` | ja | Markdown-Datei, üblich `texts/<id>.md` |
| `spec` | für Läufe | Playwright-Datei, relativ zum Paket |
| `status` | nein | `released` (Default) oder `draft` |
| `reversibility` | nein | `full`, `partial`, `none` (Default `none`) |
| `prerequisites` | nein | `personas: [..]`, `masterData: [..]`, `database: true` |
| `tags` | nein | `smoke` für Szenarien, die nur lesen oder reversibel sind |
| `textHash` | nein | 12 Hex-Zeichen, siehe unten, in Anführungszeichen |
| `timeLimitMinutes` | nein | überschreibt das Zeitlimit der Instanz |
| `dataMode` | nein | `false`, wenn das Szenario keinen Daten-Modus hat (Default `true`) |

## Paketaufbau

```
<paket>/
  package.json          {"type": "module"}, ohne dieses lädt Playwright CommonJS und der Lauf bricht ab
  manifest.yaml
  texts/<id>.md         Szenariotext, Quelle der Wahrheit
  specs/<id>.spec.ts    ein Szenario je Datei, ein `test()` je Datei
  undo/<objectType>.ts  Undo-Handler mit den Exports `check` und `undo`
  shared/               gemeinsame Bausteine (Setup-Schritte)
```

Lauffähiges Minimalbeispiel: `dev-package/`. Manifest mit allen Varianten: `backend/src/test/resources/test-package/manifest.yaml`.

## Ein Szenario erzeugen

Arbeite die Schritte in dieser Reihenfolge ab. Jeder Schritt endet an seinem Kriterium.

1. **Text lesen.** Kriterium: Jeder fachliche Schritt des Textes hat einen Namen für `step()`, jede erwähnte Rolle eine Persona, jedes angelegte Objekt einen `objectType`.
2. **Manifest-Eintrag anlegen** mit `status: draft`. Kriterium: `id`, `title`, `path` (Bereich, Feature, Szenario), `text`, `spec`, `reversibility`, `prerequisites.personas` stehen im Eintrag und decken jede Persona, die der Code anfordert. Freigeben (`released`) darf nur ein Mensch nach Review und erfolgreichem Lauf.
3. **Spec schreiben** nach dem Muster unten. Kriterium: Der Spec importiert nur aus `@basis/runtime`, enthält genau ein `test()`, und jede Erzeugung in der App wird direkt danach mit `registerUndo` protokolliert.
4. **Undo-Handler schreiben**, wenn `reversibility` `full` oder `partial` ist. Kriterium: Für jeden `handler`, der in einem `registerUndo` vorkommt, existiert die Datei, sie exportiert `check` und `undo`.
5. **`textHash` setzen** (Befehl unten). Kriterium: Der Hash entspricht der aktuellen Textdatei.
6. **Prüfen** in zwei Stufen (Abschnitt "Lokal prüfen"). Kriterium Stufe 1: `tsc` meldet nichts. Kriterium Stufe 2: Der Lauf ist `passed`, im Daten-Modus endet er an `dataReady()` als `passed`, und `POST /api/runs/<id>/undo` meldet jedes Objekt als `reverted`.

Ändert sich der Text, wiederhole die Schritte 3 bis 6. Ein veralteter `textHash` zeigt dem Fachtester "Code veraltet".

## Muster

Manifest:

```yaml
- id: antrag-genehmigen
  title: Antrag genehmigen
  status: draft
  reversibility: full
  path: [Anträge, Bearbeitung, Antrag genehmigen]
  tags: []
  prerequisites:
    personas: [antragsteller, sachbearbeiter]
  text: texts/antrag-genehmigen.md
  spec: specs/antrag-genehmigen.spec.ts
  textHash: "<12 Hex-Zeichen>"
```

Spec (Personenwechsel, Undo, Daten-Modus):

```ts
import { test, expect, step, personas, registerUndo, dataReady, reportResult, runConfig } from '@basis/runtime';

test('Clerk approves an application', async ({ browser }) => {
  const p = await step('Personas bereitstellen', () => personas(browser, ['antragsteller', 'sachbearbeiter']));
  const appUrl = runConfig().appUrl;
  const title = `Antrag ${Date.now().toString(36)}`; // eindeutiger Wert mit Zufallsanteil

  const id = await step('Antrag anlegen', () =>
    p.as('antragsteller', async (page) => {
      await page.goto(appUrl);
      // ... Antrag mit `title` anlegen, ID aus der App lesen
      return '4711';
    }),
  );
  await registerUndo({ objectType: 'antrag', id, handler: 'undo/antrag.ts', params: { antragId: id, persona: 'antragsteller' } });
  await reportResult({ kind: 'id', name: 'Antrag', value: id });
  dataReady(); // Ende des Daten-Modus, im Testkörper, nie in step()

  await step('Antrag genehmigen', () =>
    p.as('sachbearbeiter', async (page) => {
      // ... genehmigen
      await expect(page.getByText('Genehmigt')).toBeVisible();
    }),
  );
});
```

Handler `undo/antrag.ts`:

```ts
import type { UndoContext } from '@basis/runtime';

export async function check({ params, as }: UndoContext) {
  // true, wenn der erwartete Zustand gilt, sonst { ok: false, hint } (das Objekt wird übersprungen)
  return as(String(params.persona), async (page) => (await page.getByText(String(params.antragId)).count()) > 0 || { ok: false, hint: 'Antrag nicht mehr vorhanden' });
}

export async function undo({ params, as }: UndoContext) {
  await as(String(params.persona), async (page) => {
    // ... Gegenschritt über UI oder API der App
  });
}
```

`textHash` berechnen (die ersten 12 Zeichen des SHA-256 über die Bytes der Datei):

```sh
shasum -a 256 texts/antrag-genehmigen.md | cut -c1-12
```

## Lokal prüfen

`<basis>` ist der Klon dieses Repos, `<basis>/runtime` muss gebaut sein (`npm ci && npm run build` dort).

**Stufe 1, ohne Backend und App** (Sekunden): Typen und alles, was ohne App läuft.

```sh
mkdir -p node_modules/@basis && ln -sfn <basis>/runtime node_modules/@basis/runtime
<basis>/runtime/node_modules/.bin/tsc --noEmit -p .   # tsconfig: module/moduleResolution nodenext, strict, include specs, undo, shared
<basis>/runtime/node_modules/.bin/playwright test --config=node_modules/@basis/runtime/dist/playwright.config.js specs/<id>.spec.ts
```

Das `tsconfig.json` des Pakets: `{"compilerOptions":{"module":"nodenext","moduleResolution":"nodenext","target":"es2022","strict":true,"noEmit":true,"skipLibCheck":true},"include":["specs","undo","shared"]}`.
Specs, die `runConfig()`, `personas()` oder `registerUndo()` aufrufen, brauchen die Umgebung des Backends und scheitern in Stufe 1 mit "Das Szenario läuft nicht unter der Basis". Das ist erwartet, sie gehören in Stufe 2.

**Stufe 2, mit Backend, Personas und App** (Login, Daten-Modus, Undo): Das gebaute Backend (`<basis>/backend/target/quarkus-app/quarkus-run.jar`, `mvn package`) läuft mit dem Paket und der Instanzkonfiguration (`docs/konfiguration.md`). Ein Mensch gibt URLs und Personas vor, Voraussetzungen der App: `docs/betrieb.md`, "Voraussetzungen der App under test".

```sh
BASIS_CONFIG_PATH=<config.yaml> BASIS_SECRETS_PATH=<secrets-dir> BASIS_DATA_PATH=<leeres-dir> \
BASIS_PACKAGE_DIRECTORY=<paket> BASIS_RUNTIME_PACKAGE_JSON=<basis>/runtime/package.json \
BASIS_UNDO_CONFIG=<basis>/runtime/dist/undo.config.js QUARKUS_HTTP_PORT=18081 \
BASIS_RUNNER_COMMAND="node <basis>/runtime/node_modules/@playwright/test/cli.js test --config=<basis>/runtime/dist/playwright.config.js --reporter=<basis>/runtime/dist/reporter.js" \
java -jar <basis>/backend/target/quarkus-app/quarkus-run.jar
```

Danach per API (Basic-Auth aus der Konfiguration), jeweils auf `status` in `GET /api/runs/<id>` (Feld `run.status`) warten:
1. `POST /api/runs` mit `{"scenarioId":"<id>","confirmed":true}`: erwartet `passed`.
2. `POST /api/runs` mit `"dataMode": true`: erwartet `passed`, `results` gefüllt, `GET /api/runs/<id>/run-log` zeigt die Einträge `open`.
3. `POST /api/runs/<id>/undo` für den Daten-Lauf: erwartet `passed`, Einträge `reverted`.

Bei `failed` steht die Ursache in `errorClass` und `errorMessage` (`assertion`: App-Verhalten, `environment`: Login, Voraussetzung oder Erreichbarkeit, `tool`: Selektor oder Code im Szenario).

## Regeln, die der Code nicht verrät

- **Anmeldung:** Personen über `personas()` oder `signIn()` anmelden, nie selbst in die Login-Maske tippen. Die Runtime hält Passwörter aus dem Trace.
- **Namen:** `step()`-Namen sind deutsch und fachlich, der Fachtester liest sie live. Bezeichner und Testnamen sind englisch (`GLOSSARY.md`, "Sprache im Code").
- **Daten:** Texte und Namen der angelegten Objekte enthalten einen Zufallsanteil. Das Undo findet Objekte über die ID im Lauf-Protokoll.
- **Undo-Eintrag sofort:** `registerUndo` steht direkt nach der Erzeugung, vor dem nächsten Schritt. `params.persona` nennt die Persona, die der Handler braucht.
- **Handler stabil halten:** Ein Paket-Update darf keinen Handler entfernen oder umbenennen, den offene Protokolle referenzieren. Die Handler lesen nur `params`, nie Zustand aus dem Szenario.
- **Reversibilität ehrlich deklarieren:** `full`, wenn jedes angelegte Objekt einen Handler hat, `partial`, wenn nicht, sonst `none`. Bei `none` fragt die UI vor dem Start nach.
- **Abgeschlossen:** Ein Szenario baut seine Vorbedingungen selbst auf und hängt an keinem anderen Szenario. Wiederverwendbares Setup liegt in `shared/`.
- **Stammdaten und DB:** Was die Umgebung mitbringen muss, steht unter `prerequisites.masterData`. DB-Zugriff braucht `prerequisites.database: true`.
- **Daten-Modus:** Hat ein Szenario keinen sinnvollen Datenstand, setze `dataMode: false`. Sonst muss `dataReady()` im Testkörper aufgerufen werden, sonst scheitert der Daten-Lauf als Tool-Fehler.
- **Smoke:** Nur lesende oder reversible Szenarien bekommen den Tag `smoke`.
- **Playwright-Konfiguration:** Das Paket bringt keine eigene `playwright.config.*` mit, die der Runtime gilt.
- **Zusätzliche npm-Abhängigkeiten:** Sie werden beim Image-Build installiert (`example-package/Dockerfile`), nie zur Laufzeit.

## Noch offen

- Der Freigabe-Nachweis (Lauf-ID, Datum, Umgebung im Manifest, `requirements.md`, "Qualitätssicherung") hat noch kein Manifest-Feld. Bis dahin gilt: Der Mensch setzt `released` erst nach Review und erfolgreichem Lauf, und hält den Nachweis außerhalb des Manifests fest.
- `example-package/` ist ein leeres Gerüst. Das lauffähige Vorbild ist `dev-package/`.
