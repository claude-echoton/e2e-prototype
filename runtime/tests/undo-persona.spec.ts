import { test, expect } from '@playwright/test';
import { createServer } from 'node:http';
import { mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { ende, fuehreAus } from './support/lauf.js';
import { startUmgebung, type Umgebung } from './support/umgebung.js';

// Seam gegen Dummy-App: Der Undo-Lauf loggt die Persona aus dem Protokoll über die echte Keycloak-Maske ein.
let umgebung: Umgebung;

test.beforeAll(async () => {
  umgebung = await startUmgebung();
});

test.afterAll(async () => {
  await umgebung?.stop();
});

const KONFIG = fileURLToPath(new URL('../src/undo.config.ts', import.meta.url));
const PAKET = fileURLToPath(new URL('../fixtures/undo-paket', import.meta.url));

async function undoLauf(persona: string, passwort: string) {
  const ereignisse: Record<string, unknown>[] = [];
  const server = createServer((req, res) => {
    let body = '';
    req.on('data', (d) => (body += d));
    req.on('end', () => {
      ereignisse.push(JSON.parse(body));
      res.writeHead(204).end();
    });
  });
  await new Promise<void>((fertig) => server.listen(0, '127.0.0.1', fertig));
  const port = (server.address() as { port: number }).port;
  const verzeichnis = mkdtempSync(join(tmpdir(), 'basis-undo-'));
  const protokoll = join(verzeichnis, 'undo-protokoll.json');
  writeFileSync(
    protokoll,
    JSON.stringify([{ nr: 1, typ: 'antrag', id: 'A1', handler: 'undo/persona.ts', params: { persona, appUrl: umgebung.appUrl } }]),
  );
  try {
    const ergebnis = await fuehreAus(undefined, {
      BASIS_LOOPBACK_URL: `http://127.0.0.1:${port}`,
      BASIS_LAUF_TOKEN: 't',
      BASIS_LAUF_ID: 'undo-lauf',
      BASIS_UNDO_PROTOKOLL: protokoll,
      BASIS_PAKET_PFAD: PAKET,
      BASIS_SESSIONS_PFAD: join(verzeichnis, 'sessions'),
      BASIS_LAUF_PFAD: verzeichnis,
      BASIS_APP_URL: umgebung.appUrl,
      BASIS_IDP_URL: 'http://idp.invalid',
      BASIS_PERSONAS: JSON.stringify([{ name: 'antragsteller', rolle: 'Antragsteller', benutzername: 'antragsteller', passwort }]),
    }, [`--config=${KONFIG}`]);
    return { ergebnis, ereignisse };
  } finally {
    server.close();
  }
}

test('Der Undo-Lauf loggt die Persona des Eintrags ein und der Handler arbeitet in ihrer Session', async () => {
  const { ergebnis, ereignisse } = await undoLauf('antragsteller', 'geheim-antragsteller');

  expect(ende(ergebnis)).toEqual({ basis: 1, typ: 'ende', status: 'bestanden' });
  expect(ereignisse).toEqual([{ basis: 1, typ: 'undo-ergebnis', nr: 1, objektTyp: 'antrag', id: 'A1', status: 'zurueckgebaut' }]);
});

test('Scheitert der Login der Persona, läuft kein Gegenschritt und der Lauf ist ein Umgebungsfehler', async () => {
  const { ergebnis, ereignisse } = await undoLauf('antragsteller', 'falsches-passwort-xyz');

  expect(ende(ergebnis)).toMatchObject({ status: 'fehlgeschlagen', fehler: { klasse: 'umgebung' } });
  expect(ereignisse).toEqual([]);
  expect(JSON.stringify(ergebnis.ereignisse)).not.toContain('falsches-passwort-xyz');
});

test('Eine nicht konfigurierte Persona ist ein Umgebungsfehler vor dem ersten Gegenschritt', async () => {
  const { ergebnis, ereignisse } = await undoLauf('unbekannt', 'x');

  expect(ende(ergebnis)).toMatchObject({ status: 'fehlgeschlagen', fehler: { klasse: 'umgebung' } });
  expect(ereignisse).toEqual([]);
});
