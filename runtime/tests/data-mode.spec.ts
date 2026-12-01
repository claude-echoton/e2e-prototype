import { test, expect } from '@playwright/test';
import { createServer, type Server } from 'node:http';
import { dataReady, reportResult } from '../src/index.js';
import { endOf, runScenario } from './support/run.js';

let server: Server;
let received: { url?: string; auth?: string; body: string }[];
let loopbackEnv: Record<string, string>;

test.beforeEach(async () => {
  received = [];
  server = createServer((req, res) => {
    let body = '';
    req.on('data', (d) => (body += d));
    req.on('end', () => {
      received.push({ url: req.url, auth: req.headers.authorization, body });
      res.writeHead(204).end();
    });
  });
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  loopbackEnv = {
    BASIS_LOOPBACK_URL: `http://127.0.0.1:${(server.address() as { port: number }).port}`,
    BASIS_RUN_ID: 'run-test',
    BASIS_RUN_TOKEN: 'secret-token',
  };
});

test.afterEach(() => {
  server.close();
});

const steps = (result: Awaited<ReturnType<typeof runScenario>>) =>
  result.events.filter((e) => e.type === 'step').map((e) => `${(e as { name: string }).name}:${(e as { status: string }).status}`);

const results = () =>
  received.filter((e) => e.url?.endsWith('/events')).map((e) => JSON.parse(e.body) as Record<string, string>);

test('In normal mode the scenario runs past dataReady', async () => {
  const run = await runScenario('data.spec.ts', loopbackEnv);

  expect(endOf(run)).toEqual({ basis: 1, type: 'end', status: 'passed' });
  expect(run.exitCode).toBe(0);
  expect(steps(run)).toContain('Antrag einreichen:ok');
  expect(results()).toHaveLength(3);
});

test('In data mode the run ends successfully at dataReady', async () => {
  const run = await runScenario('data.spec.ts', { ...loopbackEnv, BASIS_DATA_MODE: '1' });

  expect(endOf(run)).toEqual({ basis: 1, type: 'end', status: 'passed' });
  expect(run.exitCode).toBe(0);
  expect(steps(run)).toEqual(['Antrag 4711 anlegen:started', 'Antrag 4711 anlegen:ok']);
  expect(run.lines.join('\n')).not.toContain('Antrag eingereicht');
});

test('reportResult reports ID, login and link to the backend with the token', async () => {
  await runScenario('data.spec.ts', { ...loopbackEnv, BASIS_DATA_MODE: '1' });

  expect(results()).toEqual([
    { basis: 1, type: 'result', kind: 'id', name: 'Antrag', value: '4711' },
    { basis: 1, type: 'result', kind: 'login', name: 'Antragsteller', value: 'antragsteller' },
    { basis: 1, type: 'result', kind: 'link', name: 'Antrag öffnen', value: 'https://app.example/antraege/4711' },
  ]);
  const firstMessage = received.find((e) => e.body.includes('"result"'));
  expect(firstMessage).toMatchObject({ url: '/internal/runs/run-test/events', auth: 'Bearer secret-token' });
});

test('In data mode without dataReady the run fails as a tool error', async () => {
  const run = await runScenario('data-without-ready.spec.ts', { BASIS_DATA_MODE: '1' });

  expect(endOf(run)).toMatchObject({ status: 'failed', error: { errorClass: 'tool' } });
  expect(JSON.stringify(endOf(run))).toContain('dataReady');
});

test('An error before dataReady fails data mode with its error class', async () => {
  const run = await runScenario('data-failure.spec.ts', { BASIS_DATA_MODE: '1' });

  expect(endOf(run)).toMatchObject({ status: 'failed', error: { errorClass: 'assertion' } });
});

test('If reportResult fails, the scenario fails as a tool error', async () => {
  const run = await runScenario('data.spec.ts', { ...loopbackEnv, BASIS_LOOPBACK_URL: 'http://127.0.0.1:1' });

  expect(endOf(run)).toMatchObject({ status: 'failed', error: { errorClass: 'tool' } });
});

test.describe('reportResult validates its input', () => {
  const env = { BASIS_LOOPBACK_URL: 'http://127.0.0.1:1', BASIS_RUN_ID: 'x', BASIS_RUN_TOKEN: 'x' };

  test('unknown kind', async () => {
    await expect(reportResult({ kind: 'geheim' as 'id', name: 'a', value: 'b' }, env)).rejects.toThrow("'kind'");
  });

  test('empty name or value', async () => {
    await expect(reportResult({ kind: 'id', name: ' ', value: 'b' }, env)).rejects.toThrow("'name'");
    await expect(reportResult({ kind: 'id', name: 'a', value: '' }, env)).rejects.toThrow("'value'");
  });

  test('text too long', async () => {
    await expect(reportResult({ kind: 'id', name: 'a', value: 'x'.repeat(501) }, env)).rejects.toThrow('500');
  });

  test('link without http or https', async () => {
    await expect(reportResult({ kind: 'link', name: 'a', value: 'javascript:alert(1)' }, env)).rejects.toThrow('http');
  });
});

test('dataReady does nothing outside data mode', () => {
  expect(() => dataReady({})).not.toThrow();
  expect(() => dataReady({ BASIS_DATA_MODE: '0' })).not.toThrow();
});

test('dataReady inside a step also ends the run successfully', async () => {
  const run = await runScenario('data-in-step.spec.ts', { BASIS_DATA_MODE: '1' });

  expect(endOf(run)).toEqual({ basis: 1, type: 'end', status: 'passed' });
  expect(steps(run)).toEqual(['Anlegen:started', 'Anlegen:ok']);
});
