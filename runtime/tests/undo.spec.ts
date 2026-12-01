import { test, expect } from '@playwright/test';
import { createServer } from 'node:http';
import { existsSync, mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { endOf, runScenario } from './support/run.js';
import {
  requiredPersonas,
  runUndo,
  loadHandlerFromPackage,
  type UndoDependencies,
  type UndoRunLogEntry,
} from '../src/undo.js';

const CONFIG = fileURLToPath(new URL('../src/undo.config.ts', import.meta.url));
const PACKAGE_DIR = fileURLToPath(new URL('../fixtures/undo-package', import.meta.url));

function entry(nr: number, handler: string, params: Record<string, unknown> = {}): UndoRunLogEntry {
  return { nr, objectType: 'antrag', id: `A${nr}`, handler, params };
}

interface Reported {
  nr: number;
  status: string;
  message?: string;
}

function deps(handler: Record<string, unknown>, reported: Reported[], order: string[] = []): UndoDependencies {
  return {
    loadHandler: async (path) => {
      if (!(path in handler)) throw new Error(`Handler '${path}' nicht ladbar`);
      return handler[path];
    },
    context: (e) => ({ objectType: e.objectType, id: e.id, params: e.params, as: () => Promise.reject(new Error('no persona')) }),
    report: async (e, status, message) => {
      reported.push({ nr: e.nr, status, ...(message ? { message } : {}) });
    },
    step: async (name, body) => {
      order.push(name);
      return body();
    },
  };
}

test('check runs before each compensating action, a deviating state is skipped', async () => {
  const calls: string[] = [];
  const handler = {
    ok: {
      check: () => (calls.push('check ok'), true),
      undo: () => void calls.push('undo ok'),
    },
    deviating: {
      check: () => (calls.push('check deviating'), { ok: false, hint: 'Status ist nicht mehr neu' }),
      undo: () => void calls.push('undo deviating'),
    },
    withoutHint: { check: async () => false, undo: () => void calls.push('undo withoutHint') },
  };
  const reported: Reported[] = [];

  const summary = await runUndo([entry(3, 'ok'), entry(2, 'deviating'), entry(1, 'withoutHint')], deps(handler, reported));

  expect(calls).toEqual(['check ok', 'undo ok', 'check deviating']);
  expect(reported).toEqual([
    { nr: 3, status: 'reverted' },
    { nr: 2, status: 'skipped', message: 'Status ist nicht mehr neu' },
    { nr: 1, status: 'skipped', message: 'Zustand weicht vom erwarteten ab' },
  ]);
  expect(summary).toEqual({ reverted: 1, skipped: 2, failed: [] });
});

test('a failed compensating action does not stop the others and is reported', async () => {
  const handler = {
    broken: { check: () => true, undo: () => Promise.reject(new Error('Gegenschritt kaputt\nStack')) },
    checkBroken: {
      check: () => {
        throw new Error('check broken');
      },
      undo: () => {},
    },
    ok: { check: () => true, undo: () => {} },
    incomplete: { check: () => true },
  };
  const reported: Reported[] = [];

  const summary = await runUndo(
    [entry(1, 'broken'), entry(2, 'checkBroken'), entry(3, 'incomplete'), entry(4, 'missing'), entry(5, 'ok')],
    deps(handler, reported),
  );

  expect(reported.map((g) => `${g.nr}:${g.status}`)).toEqual(['1:failed', '2:failed', '3:failed', '4:failed', '5:reverted']);
  expect(reported[0].message).toBe('Gegenschritt kaputt');
  expect(reported[2].message).toContain("nicht beide Funktionen 'check' und 'undo'");
  expect(summary.reverted).toBe(1);
  expect(summary.failed.map((f) => f.nr)).toEqual([1, 2, 3, 4]);
});

test('if the backend cannot accept the result, the undo run aborts', async () => {
  const d = deps({ ok: { check: () => true, undo: () => {} } }, []);
  d.report = () => Promise.reject(new Error('Backend hat den Aufruf abgelehnt (HTTP 400)'));

  await expect(runUndo([entry(1, 'ok')], d)).rejects.toThrow('HTTP 400');
});

test('required personas come from params.persona and are unique', () => {
  expect(
    requiredPersonas([
      entry(1, 'h', { persona: 'antragsteller' }),
      entry(2, 'h', { persona: 'antragsteller' }),
      entry(3, 'h', { persona: 'sachbearbeiter' }),
      entry(4, 'h', { persona: '' }),
      entry(5, 'h', { persona: 5 }),
      entry(6, 'h'),
    ]),
  ).toEqual(['antragsteller', 'sachbearbeiter']);
});

test('Handler paths must not leave the package', async () => {
  const lade = loadHandlerFromPackage(PACKAGE_DIR);

  await expect(lade('../../src/index.ts')).rejects.toThrow('außerhalb des Pakets');
  await expect(lade('/etc/passwd')).rejects.toThrow('außerhalb des Pakets');
  await expect(lade('.')).rejects.toThrow('außerhalb des Pakets');
  await expect(lade('undo/gibt-es-nicht.ts')).rejects.toThrow('nicht ladbar');
});

interface FakeBackend {
  env: Record<string, string>;
  events: Record<string, unknown>[];
  stop: () => void;
}

async function fakeBackend(): Promise<FakeBackend> {
  const events: Record<string, unknown>[] = [];
  const server = createServer((req, res) => {
    let body = '';
    req.on('data', (d) => (body += d));
    req.on('end', () => {
      if (req.headers.authorization === 'Bearer undo-token') events.push(JSON.parse(body));
      res.writeHead(req.headers.authorization === 'Bearer undo-token' ? 204 : 401).end();
    });
  });
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  const port = (server.address() as { port: number }).port;
  return {
    events,
    stop: () => server.close(),
    env: { BASIS_LOOPBACK_URL: `http://127.0.0.1:${port}`, BASIS_RUN_TOKEN: 'undo-token' },
  };
}

function undoEnv(backend: FakeBackend, entries: UndoRunLogEntry[]): Record<string, string> {
  const directory = mkdtempSync(join(tmpdir(), 'basis-undo-'));
  const runLog = join(directory, 'undo-run-log.json');
  writeFileSync(runLog, JSON.stringify(entries));
  return {
    ...backend.env,
    BASIS_RUN_ID: 'undo-run',
    BASIS_UNDO_RUN_LOG: runLog,
    BASIS_PACKAGE_PATH: PACKAGE_DIR,
    BASIS_SESSIONS_PATH: join(directory, 'sessions'),
    BASIS_RUN_PATH: directory,
    BASIS_APP_URL: 'http://127.0.0.1:1',
    BASIS_IDP_URL: 'http://idp.invalid',
  };
}

function createFile(): string {
  const path = join(mkdtempSync(join(tmpdir(), 'basis-object-')), 'object.txt');
  writeFileSync(path, 'created');
  return path;
}

test('The runtime undo run calls the package handlers and reports the result per object', async () => {
  const backend = await fakeBackend();
  const existing = createFile();
  const deleted = join(mkdtempSync(join(tmpdir(), 'basis-object-')), 'gone.txt');
  const entries = [
    entry(3, 'undo/file.ts', { file: existing }),
    entry(2, 'undo/file.ts', { file: deleted }),
  ];

  let result;
  try {
    result = await runScenario(undefined, undoEnv(backend, entries), [`--config=${CONFIG}`]);
  } finally {
    backend.stop();
  }

  expect(endOf(result)).toEqual({ basis: 1, type: 'end', status: 'passed' });
  expect(result.exitCode).toBe(0);
  expect(existsSync(existing)).toBe(false);
  expect(backend.events).toEqual([
    { basis: 1, type: 'undo-result', nr: 3, objectType: 'antrag', id: 'A3', status: 'reverted' },
    { basis: 1, type: 'undo-result', nr: 2, objectType: 'antrag', id: 'A2', status: 'skipped', message: 'Datei existiert nicht mehr' },
  ]);
  expect(result.events.filter((e) => e.type === 'step' && e.status === 'ok').map((e) => (e as { name: string }).name)).toEqual([
    'Undo antrag A3',
    'Undo antrag A2',
  ]);
});

test('A failed compensating action fails the undo run, the others keep running', async () => {
  const backend = await fakeBackend();
  const existing = createFile();
  const entries = [entry(2, 'undo/broken-undo.ts'), entry(1, 'undo/file.ts', { file: existing })];

  let result;
  try {
    result = await runScenario(undefined, undoEnv(backend, entries), [`--config=${CONFIG}`]);
  } finally {
    backend.stop();
  }

  expect(endOf(result)).toMatchObject({ status: 'failed', error: { errorClass: 'tool' } });
  expect(JSON.stringify(endOf(result))).toContain('1 Objekte nicht zurückgebaut (antrag A2: Gegenschritt kaputt)');
  expect(existsSync(existing)).toBe(false);
  expect(backend.events.map((e) => e.status)).toEqual(['failed', 'reverted']);
});

test('Without a run log path the undo run fails with a clear message', async () => {
  const backend = await fakeBackend();
  let result;
  try {
    result = await runScenario(undefined, backend.env, [`--config=${CONFIG}`]);
  } finally {
    backend.stop();
  }

  expect(JSON.stringify(endOf(result))).toContain('BASIS_UNDO_RUN_LOG fehlt');
});
