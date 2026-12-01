import { test, expect } from '@playwright/test';
import { createServer } from 'node:http';
import { existsSync, mkdtempSync, readFileSync, readdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { ende, fuehreAus } from './support/lauf.js';
import { startUmgebung, type Umgebung } from './support/umgebung.js';

// Seam gegen Dummy-App: Kindprozess wie im Backend, Persona-Login über die echte Keycloak-Maske.
let umgebung: Umgebung;

test.beforeAll(async () => {
  umgebung = await startUmgebung();
});

test.afterAll(async () => {
  await umgebung?.stop();
});

function laufEnv(
  passwort = 'geheim-antragsteller',
  appUrl = umgebung.appUrl,
  sessionsPfad = mkdtempSync(join(tmpdir(), 'basis-sessions-')),
): Record<string, string> {
  return {
    BASIS_LAUF_ID: 'lauf-test',
    BASIS_APP_URL: appUrl,
    BASIS_IDP_URL: 'http://idp.invalid',
    BASIS_SESSIONS_PFAD: sessionsPfad,
    BASIS_LAUF_PFAD: mkdtempSync(join(tmpdir(), 'basis-lauf-')),
    BASIS_PERSONAS: JSON.stringify([
      { name: 'antragsteller', rolle: 'Antragsteller', benutzername: 'antragsteller', passwort },
      { name: 'sachbearbeiter', rolle: 'Sachbearbeiter', benutzername: 'sachbearbeiter', passwort: 'geheim-sachbearbeiter' },
    ]),
  };
}

test('Szenario meldet sich über die OIDC-Maske an und besteht', async () => {
  const ergebnis = await fuehreAus('login.spec.ts', laufEnv());

  expect(ende(ergebnis)).toEqual({ basis: 1, typ: 'ende', status: 'bestanden' });
  expect(ergebnis.exitCode).toBe(0);
  expect(ergebnis.ereignisse.filter((e) => e.typ === 'schritt').map((e) => `${(e as { name: string }).name}:${(e as { status: string }).status}`)).toEqual([
    'Als antragsteller anmelden:gestartet',
    'Als antragsteller anmelden:ok',
    'Startseite zeigt den Benutzer:gestartet',
    'Startseite zeigt den Benutzer:ok',
  ]);
});

test('Falsches Passwort ist ein Umgebungsfehler und das Passwort steht nicht in der Meldung', async () => {
  const ergebnis = await fuehreAus('login.spec.ts', laufEnv('falsches-passwort-xyz'));

  const e = ende(ergebnis);
  expect(e).toMatchObject({ typ: 'ende', status: 'fehlgeschlagen', fehler: { klasse: 'umgebung' } });
  expect(JSON.stringify(ergebnis.ereignisse)).not.toContain('falsches-passwort-xyz');
});

test('Nicht erreichbare App ist ein Umgebungsfehler', async () => {
  const ergebnis = await fuehreAus('login.spec.ts', laufEnv('x', 'http://127.0.0.1:1'));

  expect(ende(ergebnis)).toMatchObject({ status: 'fehlgeschlagen', fehler: { klasse: 'umgebung' } });
});

test('Unbekannte Persona ist ein Umgebungsfehler (Voraussetzung)', async () => {
  const ergebnis = await fuehreAus('login-persona-unbekannt.spec.ts', laufEnv());

  const e = ende(ergebnis);
  expect(e).toMatchObject({ status: 'fehlgeschlagen', fehler: { klasse: 'umgebung' } });
  expect(JSON.stringify(e)).toContain('Voraussetzung nicht erfüllt');
});

test('Eine Persona außerhalb der Manifest-Deklaration endet als Umgebungsfehler vor dem Login', async () => {
  const env = laufEnv();
  const ergebnis = await fuehreAus('login.spec.ts', { ...env, BASIS_PERSONAS_DEKLARIERT: JSON.stringify(['sachbearbeiter']) });

  expect(ende(ergebnis)).toMatchObject({
    status: 'fehlgeschlagen',
    fehler: { klasse: 'umgebung', nachricht: expect.stringContaining('Voraussetzung nicht erfüllt: Persona antragsteller nicht im Manifest deklariert') },
  });
  expect(existsSync(join(env.BASIS_SESSIONS_PFAD, 'antragsteller.json'))).toBe(false);
});

test('Auch personas() prüft die Manifest-Deklaration, bevor eine Persona eingeloggt wird', async () => {
  const env = laufEnv();
  const ergebnis = await fuehreAus('personas-wechsel.spec.ts', { ...env, BASIS_PERSONAS_DEKLARIERT: '[]' });

  expect(ende(ergebnis)).toMatchObject({ status: 'fehlgeschlagen', fehler: { klasse: 'umgebung' } });
  expect(existsSync(join(env.BASIS_SESSIONS_PFAD, 'antragsteller.json'))).toBe(false);
});

test('Eine im Manifest deklarierte Persona meldet sich an', async () => {
  const ergebnis = await fuehreAus('login.spec.ts', { ...laufEnv(), BASIS_PERSONAS_DEKLARIERT: JSON.stringify(['antragsteller']) });

  expect(ende(ergebnis)).toEqual({ basis: 1, typ: 'ende', status: 'bestanden' });
});

test('Exception im Szenariocode ist ein Tool-Fehler', async () => {
  const ergebnis = await fuehreAus('tool-fehler.spec.ts', laufEnv());

  expect(ende(ergebnis)).toMatchObject({ status: 'fehlgeschlagen', fehler: { klasse: 'tool' } });
  expect(JSON.stringify(ende(ergebnis))).toContain('Kaputter Szenariocode');
});

test('Fehlender Selektor ist ein Tool-Fehler', async () => {
  const ergebnis = await fuehreAus('selektor-fehler.spec.ts', laufEnv());

  expect(ende(ergebnis)).toMatchObject({ status: 'fehlgeschlagen', fehler: { klasse: 'tool' } });
});

test('Playwright-Zeitlimit des Tests ist ein Umgebungsfehler', async () => {
  const ergebnis = await fuehreAus('zeitlimit.spec.ts', laufEnv(), ['--timeout=500']);

  expect(ende(ergebnis)).toMatchObject({ status: 'fehlgeschlagen', fehler: { klasse: 'umgebung' } });
});

test('Eine Datei ohne Test ist ein Tool-Fehler', async () => {
  const ergebnis = await fuehreAus('leer.spec.ts', laufEnv());

  expect(ende(ergebnis)).toMatchObject({ status: 'fehlgeschlagen', fehler: { klasse: 'tool' } });
});

test('Szenario wechselt nacheinander zwischen zwei Personas', async () => {
  const sessionsPfad = mkdtempSync(join(tmpdir(), 'basis-sessions-'));
  const ergebnis = await fuehreAus('personas-wechsel.spec.ts', laufEnv(undefined, undefined, sessionsPfad));

  expect(ende(ergebnis)).toEqual({ basis: 1, typ: 'ende', status: 'bestanden' });
  expect(readdirSync(sessionsPfad).sort()).toEqual(['antragsteller.json', 'sachbearbeiter.json']);
});

test('Eine nicht deklarierte Persona ist ein Tool-Fehler', async () => {
  const ergebnis = await fuehreAus('personas-nicht-deklariert.spec.ts', laufEnv());

  expect(ende(ergebnis)).toMatchObject({ status: 'fehlgeschlagen', fehler: { klasse: 'tool' } });
});

test('Die Sessions landen nicht im Lauf-Ergebnis', async () => {
  const env = laufEnv();
  const ergebnis = await fuehreAus('personas-wechsel.spec.ts', env);

  const cookie = JSON.parse(readFileSync(join(env.BASIS_SESSIONS_PFAD, 'antragsteller.json'), 'utf8')).cookies[0].value;
  expect(JSON.stringify(ergebnis.zeilen)).not.toContain(cookie);
  expect(readdirSync(env.BASIS_LAUF_PFAD)).toEqual([]);
});

test('Beispielszenario registriert den Undo-Eintrag, bevor es weiterläuft', async () => {
  const empfangen: { url?: string; auth?: string; body: string }[] = [];
  const backend = createServer((req, res) => {
    let body = '';
    req.on('data', (d) => (body += d));
    req.on('end', () => {
      empfangen.push({ url: req.url, auth: req.headers.authorization, body });
      res.writeHead(204).end();
    });
  });
  await new Promise<void>((fertig) => backend.listen(0, '127.0.0.1', fertig));
  const port = (backend.address() as { port: number }).port;

  try {
    const ergebnis = await fuehreAus('undo.spec.ts', {
      ...laufEnv(),
      BASIS_LOOPBACK_URL: `http://127.0.0.1:${port}`,
      BASIS_LAUF_TOKEN: 'geheim-token',
    });

    expect(ende(ergebnis)).toEqual({ basis: 1, typ: 'ende', status: 'bestanden' });
    expect(empfangen).toEqual([
      {
        url: '/intern/laeufe/lauf-test/undo',
        auth: 'Bearer geheim-token',
        body: JSON.stringify({
          basis: 1,
          typ: 'antrag',
          id: '4711',
          handler: 'undo/antrag.ts',
          params: { antragId: '4711', persona: 'antragsteller' },
        }),
      },
    ]);
  } finally {
    backend.close();
  }
});

test('Scheitert registerUndo, scheitert das Szenario als Tool-Fehler', async () => {
  const ergebnis = await fuehreAus('undo.spec.ts', { ...laufEnv(), BASIS_LOOPBACK_URL: 'http://127.0.0.1:1', BASIS_LAUF_TOKEN: 'x' });

  expect(ende(ergebnis)).toMatchObject({ status: 'fehlgeschlagen', fehler: { klasse: 'tool' } });
});

async function mitLoopback<T>(fn: (env: Record<string, string>, ergebnisse: Record<string, string>[]) => Promise<T>): Promise<T> {
  const ergebnisse: Record<string, string>[] = [];
  const backend = createServer((req, res) => {
    let body = '';
    req.on('data', (d) => (body += d));
    req.on('end', () => {
      ergebnisse.push(JSON.parse(body));
      res.writeHead(204).end();
    });
  });
  await new Promise<void>((fertig) => backend.listen(0, '127.0.0.1', fertig));
  const port = (backend.address() as { port: number }).port;
  try {
    return await fn({ BASIS_LOOPBACK_URL: `http://127.0.0.1:${port}`, BASIS_LAUF_TOKEN: 'geheim-token' }, ergebnisse);
  } finally {
    backend.close();
  }
}

test('Beispielszenario mit Daten-Modus endet gegen die Dummy-App an dataReady', async () => {
  await mitLoopback(async (loopback, ergebnisse) => {
    const ergebnis = await fuehreAus('daten-dummy-app.spec.ts', { ...laufEnv(), ...loopback, BASIS_DATEN_MODUS: '1' });

    expect(ende(ergebnis)).toEqual({ basis: 1, typ: 'ende', status: 'bestanden' });
    expect(ergebnis.exitCode).toBe(0);
    expect(ergebnis.ereignisse.filter((e) => e.typ === 'schritt').map((e) => (e as { name: string }).name)).not.toContain(
      'Startseite zeigt den Benutzer',
    );
    expect(ergebnisse.map((e) => `${e.art}:${e.wert}`)).toEqual(['login:antragsteller', `link:${umgebung.appUrl}`]);
  });
});

test('Beispielszenario mit Daten-Modus läuft im normalen Modus bis zum Ende', async () => {
  await mitLoopback(async (loopback) => {
    const ergebnis = await fuehreAus('daten-dummy-app.spec.ts', { ...laufEnv(), ...loopback });

    expect(ende(ergebnis)).toEqual({ basis: 1, typ: 'ende', status: 'bestanden' });
    expect(ergebnis.ereignisse.filter((e) => e.typ === 'schritt').map((e) => (e as { name: string }).name)).toContain(
      'Startseite zeigt den Benutzer',
    );
  });
});
