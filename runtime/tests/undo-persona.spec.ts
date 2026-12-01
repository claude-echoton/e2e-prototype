import { test, expect } from '@playwright/test';
import { createServer } from 'node:http';
import { mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { endOf, runScenario } from './support/run.js';
import { startEnvironment, type Environment } from './support/environment.js';

// Seam against the dummy app: the undo run signs in the persona from the run log through the real Keycloak form.
let environment: Environment;

test.beforeAll(async () => {
  environment = await startEnvironment();
});

test.afterAll(async () => {
  await environment?.stop();
});

const CONFIG = fileURLToPath(new URL('../src/undo.config.ts', import.meta.url));
const PACKAGE_DIR = fileURLToPath(new URL('../fixtures/undo-package', import.meta.url));

async function undoRun(persona: string, password: string) {
  const events: Record<string, unknown>[] = [];
  const server = createServer((req, res) => {
    let body = '';
    req.on('data', (d) => (body += d));
    req.on('end', () => {
      events.push(JSON.parse(body));
      res.writeHead(204).end();
    });
  });
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  const port = (server.address() as { port: number }).port;
  const directory = mkdtempSync(join(tmpdir(), 'basis-undo-'));
  const runLog = join(directory, 'undo-run-log.json');
  writeFileSync(
    runLog,
    JSON.stringify([{ nr: 1, objectType: 'antrag', id: 'A1', handler: 'undo/persona.ts', params: { persona, appUrl: environment.appUrl } }]),
  );
  try {
    const result = await runScenario(undefined, {
      BASIS_LOOPBACK_URL: `http://127.0.0.1:${port}`,
      BASIS_RUN_TOKEN: 't',
      BASIS_RUN_ID: 'undo-run',
      BASIS_UNDO_RUN_LOG: runLog,
      BASIS_PACKAGE_PATH: PACKAGE_DIR,
      BASIS_SESSIONS_PATH: join(directory, 'sessions'),
      BASIS_RUN_PATH: directory,
      BASIS_APP_URL: environment.appUrl,
      BASIS_IDP_URL: 'http://idp.invalid',
      BASIS_PERSONAS: JSON.stringify([{ name: 'antragsteller', role: 'Antragsteller', username: 'antragsteller', password: password }]),
    }, [`--config=${CONFIG}`]);
    return { result, events };
  } finally {
    server.close();
  }
}

test('The undo run signs in the entry persona and the handler works in its session', async () => {
  const { result, events } = await undoRun('antragsteller', 'geheim-antragsteller');

  expect(endOf(result)).toEqual({ basis: 1, type: 'end', status: 'passed' });
  expect(events).toEqual([{ basis: 1, type: 'undo-result', nr: 1, objectType: 'antrag', id: 'A1', status: 'reverted' }]);
});

test('If the persona login fails, no compensating action runs and the run is an environment error', async () => {
  const { result, events } = await undoRun('antragsteller', 'wrong-password-xyz');

  expect(endOf(result)).toMatchObject({ status: 'failed', error: { errorClass: 'environment' } });
  expect(events).toEqual([]);
  expect(JSON.stringify(result.events)).not.toContain('wrong-password-xyz');
});

test('An unconfigured persona is an environment error before the first compensating action', async () => {
  const { result, events } = await undoRun('unbekannt', 'x');

  expect(endOf(result)).toMatchObject({ status: 'failed', error: { errorClass: 'environment' } });
  expect(events).toEqual([]);
});
