import { test, expect } from '@playwright/test';
import { createServer } from 'node:http';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { reportToBackend, registerUndo, reportResult, type RunEvent } from '../src/index.js';
import { runScenario } from './support/run.js';

// Contract test: the backend checks the same files under contract/v1/.
const CONTRACT = (file: string) => readFileSync(fileURLToPath(new URL(`../../contract/v1/${file}`, import.meta.url)), 'utf8');

test('Reporter writes exactly the events of the contract', async () => {
  const result = await runScenario('contract.spec.ts');

  const expected = CONTRACT('reporter-ereignisse.jsonl').trim().split('\n').map((line) => JSON.parse(line));
  const actual = result.events.map((e) => {
    const k: Record<string, unknown> = { ...e };
    if ('durationMs' in k) k.durationMs = 0;
    if (e.type === 'end' && e.status === 'failed') k.error = { ...e.error, message: '<message>' };
    return k;
  });
  expect(actual).toEqual(expected);
  expect(result.exitCode).toBe(1);
});

test('Loopback call of the runtime matches the contract', async () => {
  const received: { url?: string; auth?: string; body?: string; method?: string }[] = [];
  const server = createServer((req, res) => {
    let body = '';
    req.on('data', (d) => (body += d));
    req.on('end', () => {
      received.push({ url: req.url, auth: req.headers.authorization, body, method: req.method });
      res.writeHead(204).end();
    });
  });
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  const port = (server.address() as { port: number }).port;
  const event = JSON.parse(CONTRACT('loopback-schritt.json')) as RunEvent;

  try {
    await reportToBackend(event as Exclude<RunEvent, { type: 'end' }>, {
      BASIS_LOOPBACK_URL: `http://127.0.0.1:${port}`,
      BASIS_RUN_ID: 'run-1',
      BASIS_RUN_TOKEN: 'secret-token',
    });
  } finally {
    server.close();
  }

  expect(received).toEqual([
    {
      method: 'POST',
      url: '/internal/runs/run-1/events',
      auth: 'Bearer secret-token',
      body: JSON.stringify(event),
    },
  ]);
});

test('Loopback without configuration or with a rejected token throws', async () => {
  await expect(reportToBackend({ basis: 1, type: 'start' }, {})).rejects.toThrow('Loopback nicht verfügbar');
  const server = createServer((_req, res) => res.writeHead(401).end());
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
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
  const received: { url?: string; auth?: string; body?: string }[] = [];
  const server = createServer((req, res) => {
    let body = '';
    req.on('data', (d) => (body += d));
    req.on('end', () => {
      received.push({ url: req.url, auth: req.headers.authorization, body });
      res.writeHead(status).end();
    });
  });
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  const port = (server.address() as { port: number }).port;
  const env = { BASIS_LOOPBACK_URL: `http://127.0.0.1:${port}`, BASIS_RUN_ID: 'run-1', BASIS_RUN_TOKEN: 'secret-token' };
  return { received, env, stop: () => server.close() };
}

test('registerUndo sends the entry as in the contract and returns after the response', async () => {
  const backend = await fakeBackend();
  const entry = JSON.parse(CONTRACT('loopback-undo.json')) as { objectType: string; id: string; handler: string; params: Record<string, unknown> };
  try {
    await registerUndo(entry, backend.env);
  } finally {
    backend.stop();
  }

  expect(backend.received).toEqual([
    {
      url: '/internal/runs/run-1/undo',
      auth: 'Bearer secret-token',
      body: JSON.stringify({ basis: 1, ...entry }),
    },
  ]);
  expect(JSON.parse(backend.received[0].body!)).toEqual(JSON.parse(CONTRACT('loopback-undo.json')));
});

test('reportResult sends the result as in the contract', async () => {
  const backend = await fakeBackend();
  const result = JSON.parse(CONTRACT('loopback-ergebnis.json')) as { kind: 'link'; name: string; value: string };
  try {
    await reportResult(result, backend.env);
  } finally {
    backend.stop();
  }

  expect(backend.received).toEqual([
    { url: '/internal/runs/run-1/events', auth: 'Bearer secret-token', body: CONTRACT('loopback-ergebnis.json') },
  ]);
});

test('registerUndo without params sends an empty object', async () => {
  const backend = await fakeBackend();
  try {
    await registerUndo({ objectType: 'antrag', id: '1', handler: 'undo/antrag.ts' }, backend.env);
  } finally {
    backend.stop();
  }

  expect(JSON.parse(backend.received[0].body!).params).toEqual({});
});

test('registerUndo throws on an invalid entry without calling the backend', async () => {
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

  expect(backend.received).toEqual([]);
});

test('registerUndo throws if the backend does not answer with 204 or the loopback is missing', async () => {
  const backend = await fakeBackend(500);
  try {
    await expect(registerUndo({ objectType: 't', id: '1', handler: 'h' }, backend.env)).rejects.toThrow('HTTP 500');
  } finally {
    backend.stop();
  }
  await expect(registerUndo({ objectType: 't', id: '1', handler: 'h' }, {})).rejects.toThrow('Loopback nicht verfügbar');
});

test('Undo result of the runtime matches the contract', async () => {
  const backend = await fakeBackend();
  const expected = JSON.parse(CONTRACT('loopback-undo-ergebnis.json')) as Exclude<RunEvent, { type: 'end' }>;
  try {
    await reportToBackend(expected, backend.env);
  } finally {
    backend.stop();
  }

  expect(backend.received).toEqual([
    { url: '/internal/runs/run-1/events', auth: 'Bearer secret-token', body: JSON.stringify(expected) },
  ]);
});
