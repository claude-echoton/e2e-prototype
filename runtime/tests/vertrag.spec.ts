import { test, expect } from '@playwright/test';
import { createServer } from 'node:http';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { meldeAnBackend, type Ereignis } from '../src/index.js';
import { fuehreAus } from './support/lauf.js';

// Vertragstest: Dieselben Dateien unter contract/v1/ prüft das Backend (EreignisAuswertungTest, LaufApiTest).
const VERTRAG = (datei: string) => readFileSync(fileURLToPath(new URL(`../../contract/v1/${datei}`, import.meta.url)), 'utf8');

test('Reporter schreibt genau die Ereignisse des Vertrags', async () => {
  const ergebnis = await fuehreAus('vertrag.spec.ts');

  const erwartet = VERTRAG('reporter-ereignisse.jsonl').trim().split('\n').map((z) => JSON.parse(z));
  const tatsaechlich = ergebnis.ereignisse.map((e) => {
    const k: Record<string, unknown> = { ...e };
    if ('dauerMs' in k) k.dauerMs = 0;
    if (e.typ === 'ende' && e.status === 'fehlgeschlagen') k.fehler = { ...e.fehler, nachricht: '<nachricht>' };
    return k;
  });
  expect(tatsaechlich).toEqual(erwartet);
  expect(ergebnis.exitCode).toBe(1);
});

test('Loopback-Aufruf der Runtime entspricht dem Vertrag', async () => {
  const empfangen: { url?: string; auth?: string; body?: string; methode?: string }[] = [];
  const server = createServer((req, res) => {
    let body = '';
    req.on('data', (d) => (body += d));
    req.on('end', () => {
      empfangen.push({ url: req.url, auth: req.headers.authorization, body, methode: req.method });
      res.writeHead(204).end();
    });
  });
  await new Promise<void>((fertig) => server.listen(0, '127.0.0.1', fertig));
  const port = (server.address() as { port: number }).port;
  const ereignis = JSON.parse(VERTRAG('loopback-schritt.json')) as Ereignis;

  try {
    await meldeAnBackend(ereignis as Exclude<Ereignis, { typ: 'ende' }>, {
      BASIS_LOOPBACK_URL: `http://127.0.0.1:${port}`,
      BASIS_LAUF_ID: 'lauf-1',
      BASIS_LAUF_TOKEN: 'geheim-token',
    });
  } finally {
    server.close();
  }

  expect(empfangen).toEqual([
    {
      methode: 'POST',
      url: '/intern/laeufe/lauf-1/ereignisse',
      auth: 'Bearer geheim-token',
      body: JSON.stringify(ereignis),
    },
  ]);
});

test('Loopback ohne Konfiguration oder mit abgelehntem Token wirft', async () => {
  await expect(meldeAnBackend({ basis: 1, typ: 'start' }, {})).rejects.toThrow('Loopback nicht verfügbar');
  const server = createServer((_req, res) => res.writeHead(401).end());
  await new Promise<void>((fertig) => server.listen(0, '127.0.0.1', fertig));
  const port = (server.address() as { port: number }).port;
  try {
    await expect(
      meldeAnBackend(
        { basis: 1, typ: 'start' },
        { BASIS_LOOPBACK_URL: `http://127.0.0.1:${port}`, BASIS_LAUF_ID: 'x', BASIS_LAUF_TOKEN: 'y' },
      ),
    ).rejects.toThrow('HTTP 401');
  } finally {
    server.close();
  }
});
