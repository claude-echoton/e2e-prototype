import { test, expect } from '@playwright/test';
import { createServer } from 'node:http';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { reportToBackend, registerUndo, reportResult, type RunEvent } from '../src/index.js';
import { fuehreAus } from './support/lauf.js';

// Vertragstest: Dieselben Dateien unter contract/v1/ prüft das Backend (EreignisAuswertungTest, LaufApiTest).
const VERTRAG = (datei: string) => readFileSync(fileURLToPath(new URL(`../../contract/v1/${datei}`, import.meta.url)), 'utf8');

test('Reporter schreibt genau die Ereignisse des Vertrags', async () => {
  const ergebnis = await fuehreAus('vertrag.spec.ts');

  const erwartet = VERTRAG('reporter-ereignisse.jsonl').trim().split('\n').map((z) => JSON.parse(z));
  const tatsaechlich = ergebnis.ereignisse.map((e) => {
    const k: Record<string, unknown> = { ...e };
    if ('durationMs' in k) k.durationMs = 0;
    if (e.type === 'end' && e.status === 'failed') k.error = { ...e.error, message: '<message>' };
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
  const ereignis = JSON.parse(VERTRAG('loopback-schritt.json')) as RunEvent;

  try {
    await reportToBackend(ereignis as Exclude<RunEvent, { type: 'end' }>, {
      BASIS_LOOPBACK_URL: `http://127.0.0.1:${port}`,
      BASIS_RUN_ID: 'lauf-1',
      BASIS_RUN_TOKEN: 'geheim-token',
    });
  } finally {
    server.close();
  }

  expect(empfangen).toEqual([
    {
      methode: 'POST',
      url: '/internal/runs/lauf-1/events',
      auth: 'Bearer geheim-token',
      body: JSON.stringify(ereignis),
    },
  ]);
});

test('Loopback ohne Konfiguration oder mit abgelehntem Token wirft', async () => {
  await expect(reportToBackend({ basis: 1, type: 'start' }, {})).rejects.toThrow('Loopback nicht verfügbar');
  const server = createServer((_req, res) => res.writeHead(401).end());
  await new Promise<void>((fertig) => server.listen(0, '127.0.0.1', fertig));
  const port = (server.address() as { port: number }).port;
  try {
    await expect(
      reportToBackend(
        { basis: 1, type: 'start' },
        { BASIS_LOOPBACK_URL: `http://127.0.0.1:${port}`, BASIS_RUN_ID: 'x', BASIS_RUN_TOKEN: 'y' },
      ),
    ).rejects.toThrow('HTTP 401');
  } finally {
    server.close();
  }
});

async function fakeBackend(status = 204) {
  const empfangen: { url?: string; auth?: string; body?: string }[] = [];
  const server = createServer((req, res) => {
    let body = '';
    req.on('data', (d) => (body += d));
    req.on('end', () => {
      empfangen.push({ url: req.url, auth: req.headers.authorization, body });
      res.writeHead(status).end();
    });
  });
  await new Promise<void>((fertig) => server.listen(0, '127.0.0.1', fertig));
  const port = (server.address() as { port: number }).port;
  const env = { BASIS_LOOPBACK_URL: `http://127.0.0.1:${port}`, BASIS_RUN_ID: 'lauf-1', BASIS_RUN_TOKEN: 'geheim-token' };
  return { empfangen, env, stop: () => server.close() };
}

test('registerUndo sendet den Eintrag wie im Vertrag und kehrt nach der Antwort zurück', async () => {
  const backend = await fakeBackend();
  const eintrag = JSON.parse(VERTRAG('loopback-undo.json')) as { objectType: string; id: string; handler: string; params: Record<string, unknown> };
  try {
    await registerUndo(eintrag, backend.env);
  } finally {
    backend.stop();
  }

  expect(backend.empfangen).toEqual([
    {
      url: '/internal/runs/lauf-1/undo',
      auth: 'Bearer geheim-token',
      body: JSON.stringify({ basis: 1, ...eintrag }),
    },
  ]);
  expect(JSON.parse(backend.empfangen[0].body!)).toEqual(JSON.parse(VERTRAG('loopback-undo.json')));
});

test('reportResult sendet das Ergebnis wie im Vertrag', async () => {
  const backend = await fakeBackend();
  const ergebnis = JSON.parse(VERTRAG('loopback-ergebnis.json')) as { kind: 'link'; name: string; value: string };
  try {
    await reportResult(ergebnis, backend.env);
  } finally {
    backend.stop();
  }

  expect(backend.empfangen).toEqual([
    { url: '/internal/runs/lauf-1/events', auth: 'Bearer geheim-token', body: VERTRAG('loopback-ergebnis.json') },
  ]);
});

test('registerUndo ohne params sendet ein leeres Objekt', async () => {
  const backend = await fakeBackend();
  try {
    await registerUndo({ objectType: 'antrag', id: '1', handler: 'undo/antrag.ts' }, backend.env);
  } finally {
    backend.stop();
  }

  expect(JSON.parse(backend.empfangen[0].body!).params).toEqual({});
});

test('registerUndo wirft bei ungültigem Eintrag, ohne das Backend aufzurufen', async () => {
  const backend = await fakeBackend();
  try {
    await expect(registerUndo({ objectType: '', id: '1', handler: 'h' }, backend.env)).rejects.toThrow("'objectType'");
    await expect(registerUndo({ objectType: 't', id: 1 as unknown as string, handler: 'h' }, backend.env)).rejects.toThrow("'id'");
    await expect(registerUndo({ objectType: 't', id: '1', handler: ' ' }, backend.env)).rejects.toThrow("'handler'");
    await expect(
      registerUndo({ objectType: 't', id: '1', handler: 'h', params: [1] as unknown as Record<string, unknown> }, backend.env),
    ).rejects.toThrow("'params'");
  } finally {
    backend.stop();
  }

  expect(backend.empfangen).toEqual([]);
});

test('registerUndo wirft, wenn das Backend nicht mit 204 antwortet oder der Loopback fehlt', async () => {
  const backend = await fakeBackend(500);
  try {
    await expect(registerUndo({ objectType: 't', id: '1', handler: 'h' }, backend.env)).rejects.toThrow('HTTP 500');
  } finally {
    backend.stop();
  }
  await expect(registerUndo({ objectType: 't', id: '1', handler: 'h' }, {})).rejects.toThrow('Loopback nicht verfügbar');
});

test('Undo-Ergebnis der Runtime entspricht dem Vertrag', async () => {
  const backend = await fakeBackend();
  const erwartet = JSON.parse(VERTRAG('loopback-undo-ergebnis.json')) as Exclude<RunEvent, { type: 'end' }>;
  try {
    await reportToBackend(erwartet, backend.env);
  } finally {
    backend.stop();
  }

  expect(backend.empfangen).toEqual([
    { url: '/internal/runs/lauf-1/events', auth: 'Bearer geheim-token', body: JSON.stringify(erwartet) },
  ]);
});
