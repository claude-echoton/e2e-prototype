import { test, expect } from '@playwright/test';
import { createServer, type Server } from 'node:http';
import { dataReady, reportResult } from '../src/index.js';
import { ende, fuehreAus } from './support/lauf.js';

let server: Server;
let empfangen: { url?: string; auth?: string; body: string }[];
let loopbackEnv: Record<string, string>;

test.beforeEach(async () => {
  empfangen = [];
  server = createServer((req, res) => {
    let body = '';
    req.on('data', (d) => (body += d));
    req.on('end', () => {
      empfangen.push({ url: req.url, auth: req.headers.authorization, body });
      res.writeHead(204).end();
    });
  });
  await new Promise<void>((fertig) => server.listen(0, '127.0.0.1', fertig));
  loopbackEnv = {
    BASIS_LOOPBACK_URL: `http://127.0.0.1:${(server.address() as { port: number }).port}`,
    BASIS_RUN_ID: 'lauf-test',
    BASIS_RUN_TOKEN: 'geheim-token',
  };
});

test.afterEach(() => {
  server.close();
});

const schritte = (ergebnis: Awaited<ReturnType<typeof fuehreAus>>) =>
  ergebnis.ereignisse.filter((e) => e.type === 'step').map((e) => `${(e as { name: string }).name}:${(e as { status: string }).status}`);

const ergebnisse = () =>
  empfangen.filter((e) => e.url?.endsWith('/events')).map((e) => JSON.parse(e.body) as Record<string, string>);

test('Im normalen Modus läuft das Szenario über dataReady hinaus', async () => {
  const lauf = await fuehreAus('daten.spec.ts', loopbackEnv);

  expect(ende(lauf)).toEqual({ basis: 1, type: 'end', status: 'passed' });
  expect(lauf.exitCode).toBe(0);
  expect(schritte(lauf)).toContain('Antrag einreichen:ok');
  expect(ergebnisse()).toHaveLength(3);
});

test('Im Daten-Modus endet der Lauf an dataReady erfolgreich', async () => {
  const lauf = await fuehreAus('daten.spec.ts', { ...loopbackEnv, BASIS_DATA_MODE: '1' });

  expect(ende(lauf)).toEqual({ basis: 1, type: 'end', status: 'passed' });
  expect(lauf.exitCode).toBe(0);
  expect(schritte(lauf)).toEqual(['Antrag 4711 anlegen:started', 'Antrag 4711 anlegen:ok']);
  expect(lauf.zeilen.join('\n')).not.toContain('Antrag eingereicht');
});

test('reportResult meldet ID, Login und Link mit Token an das Backend', async () => {
  await fuehreAus('daten.spec.ts', { ...loopbackEnv, BASIS_DATA_MODE: '1' });

  expect(ergebnisse()).toEqual([
    { basis: 1, type: 'result', kind: 'id', name: 'Antrag', value: '4711' },
    { basis: 1, type: 'result', kind: 'login', name: 'Antragsteller', value: 'antragsteller' },
    { basis: 1, type: 'result', kind: 'link', name: 'Antrag öffnen', value: 'https://app.example/antraege/4711' },
  ]);
  const ersteMeldung = empfangen.find((e) => e.body.includes('"result"'));
  expect(ersteMeldung).toMatchObject({ url: '/internal/runs/lauf-test/events', auth: 'Bearer geheim-token' });
});

test('Im Daten-Modus ohne dataReady scheitert der Lauf als Tool-Fehler', async () => {
  const lauf = await fuehreAus('daten-ohne-ready.spec.ts', { BASIS_DATA_MODE: '1' });

  expect(ende(lauf)).toMatchObject({ status: 'failed', error: { errorClass: 'tool' } });
  expect(JSON.stringify(ende(lauf))).toContain('dataReady');
});

test('Ein Fehler vor dataReady scheitert den Daten-Modus mit seiner Fehlerklasse', async () => {
  const lauf = await fuehreAus('daten-fehler.spec.ts', { BASIS_DATA_MODE: '1' });

  expect(ende(lauf)).toMatchObject({ status: 'failed', error: { errorClass: 'assertion' } });
});

test('Scheitert reportResult, scheitert das Szenario als Tool-Fehler', async () => {
  const lauf = await fuehreAus('daten.spec.ts', { ...loopbackEnv, BASIS_LOOPBACK_URL: 'http://127.0.0.1:1' });

  expect(ende(lauf)).toMatchObject({ status: 'failed', error: { errorClass: 'tool' } });
});

test.describe('reportResult prüft die Eingabe', () => {
  const env = { BASIS_LOOPBACK_URL: 'http://127.0.0.1:1', BASIS_RUN_ID: 'x', BASIS_RUN_TOKEN: 'x' };

  test('unbekannte Art', async () => {
    await expect(reportResult({ kind: 'geheim' as 'id', name: 'a', value: 'b' }, env)).rejects.toThrow("'kind'");
  });

  test('leerer Name oder Wert', async () => {
    await expect(reportResult({ kind: 'id', name: ' ', value: 'b' }, env)).rejects.toThrow("'name'");
    await expect(reportResult({ kind: 'id', name: 'a', value: '' }, env)).rejects.toThrow("'value'");
  });

  test('zu langer Text', async () => {
    await expect(reportResult({ kind: 'id', name: 'a', value: 'x'.repeat(501) }, env)).rejects.toThrow('500');
  });

  test('Link ohne http oder https', async () => {
    await expect(reportResult({ kind: 'link', name: 'a', value: 'javascript:alert(1)' }, env)).rejects.toThrow('http');
  });
});

test('dataReady ohne Daten-Modus tut nichts', () => {
  expect(() => dataReady({})).not.toThrow();
  expect(() => dataReady({ BASIS_DATA_MODE: '0' })).not.toThrow();
});

test('dataReady im Schritt beendet den Lauf ebenfalls erfolgreich', async () => {
  const lauf = await fuehreAus('daten-im-schritt.spec.ts', { BASIS_DATA_MODE: '1' });

  expect(ende(lauf)).toEqual({ basis: 1, type: 'end', status: 'passed' });
  expect(schritte(lauf)).toEqual(['Anlegen:started', 'Anlegen:ok']);
});
