import { test, expect } from '@playwright/test';
import { createServer } from 'node:http';
import { existsSync, mkdtempSync, readFileSync, readdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { endOf, runScenario } from './support/run.js';
import { startEnvironment, type Environment } from './support/environment.js';

// Seam against the dummy app: child process as in the backend, persona login through the real Keycloak form.
let environment: Environment;

test.beforeAll(async () => {
  environment = await startEnvironment();
});

test.afterAll(async () => {
  await environment?.stop();
});

function runEnv(
  password = 'geheim-antragsteller',
  appUrl = environment.appUrl,
  sessionsPath = mkdtempSync(join(tmpdir(), 'basis-sessions-')),
): Record<string, string> {
  return {
    BASIS_RUN_ID: 'run-test',
    BASIS_APP_URL: appUrl,
    BASIS_IDP_URL: 'http://idp.invalid',
    BASIS_SESSIONS_PATH: sessionsPath,
    BASIS_RUN_PATH: mkdtempSync(join(tmpdir(), 'basis-run-')),
    BASIS_PERSONAS: JSON.stringify([
      { name: 'antragsteller', role: 'Antragsteller', username: 'antragsteller', password: password },
      { name: 'sachbearbeiter', role: 'Sachbearbeiter', username: 'sachbearbeiter', password: 'geheim-sachbearbeiter' },
    ]),
  };
}

test('Scenario signs in through the OIDC form and passes', async () => {
  const result = await runScenario('login.spec.ts', runEnv());

  expect(endOf(result)).toEqual({ basis: 1, type: 'end', status: 'passed' });
  expect(result.exitCode).toBe(0);
  expect(result.events.filter((e) => e.type === 'step').map((e) => `${(e as { name: string }).name}:${(e as { status: string }).status}`)).toEqual([
    'Als antragsteller anmelden:started',
    'Als antragsteller anmelden:ok',
    'Startseite zeigt den Benutzer:started',
    'Startseite zeigt den Benutzer:ok',
  ]);
});

test('A wrong password is an environment error and the password is not in the message', async () => {
  const result = await runScenario('login.spec.ts', runEnv('wrong-password-xyz'));

  const e = endOf(result);
  expect(e).toMatchObject({ type: 'end', status: 'failed', error: { errorClass: 'environment' } });
  expect(JSON.stringify(result.events)).not.toContain('wrong-password-xyz');
});

test('An unreachable app is an environment error', async () => {
  const result = await runScenario('login.spec.ts', runEnv('x', 'http://127.0.0.1:1'));

  expect(endOf(result)).toMatchObject({ status: 'failed', error: { errorClass: 'environment' } });
});

test('An unknown persona is an environment error (prerequisite)', async () => {
  const result = await runScenario('login-unknown-persona.spec.ts', runEnv());

  const e = endOf(result);
  expect(e).toMatchObject({ status: 'failed', error: { errorClass: 'environment' } });
  expect(JSON.stringify(e)).toContain('Voraussetzung nicht erfüllt');
});

test('A persona outside the manifest declaration ends as an environment error before the login', async () => {
  const env = runEnv();
  const result = await runScenario('login.spec.ts', { ...env, BASIS_PERSONAS_DECLARED: JSON.stringify(['sachbearbeiter']) });

  expect(endOf(result)).toMatchObject({
    status: 'failed',
    error: { errorClass: 'environment', message: expect.stringContaining('Voraussetzung nicht erfüllt: Persona antragsteller nicht im Manifest deklariert') },
  });
  expect(existsSync(join(env.BASIS_SESSIONS_PATH, 'antragsteller.json'))).toBe(false);
});

test('personas() also checks the manifest declaration before a persona is signed in', async () => {
  const env = runEnv();
  const result = await runScenario('personas-switch.spec.ts', { ...env, BASIS_PERSONAS_DECLARED: '[]' });

  expect(endOf(result)).toMatchObject({ status: 'failed', error: { errorClass: 'environment' } });
  expect(existsSync(join(env.BASIS_SESSIONS_PATH, 'antragsteller.json'))).toBe(false);
});

test('A persona declared in the manifest signs in', async () => {
  const result = await runScenario('login.spec.ts', { ...runEnv(), BASIS_PERSONAS_DECLARED: JSON.stringify(['antragsteller']) });

  expect(endOf(result)).toEqual({ basis: 1, type: 'end', status: 'passed' });
});

test('An exception in scenario code is a tool error', async () => {
  const result = await runScenario('tool-failure.spec.ts', runEnv());

  expect(endOf(result)).toMatchObject({ status: 'failed', error: { errorClass: 'tool' } });
  expect(JSON.stringify(endOf(result))).toContain('Kaputter Szenariocode');
});

test('A missing selector is a tool error', async () => {
  const result = await runScenario('selector-failure.spec.ts', runEnv());

  expect(endOf(result)).toMatchObject({ status: 'failed', error: { errorClass: 'tool' } });
});

test('The Playwright test timeout is an environment error', async () => {
  const result = await runScenario('timeout.spec.ts', runEnv(), ['--timeout=500']);

  expect(endOf(result)).toMatchObject({ status: 'failed', error: { errorClass: 'environment' } });
});

test('A file without a test is a tool error', async () => {
  const result = await runScenario('empty.spec.ts', runEnv());

  expect(endOf(result)).toMatchObject({ status: 'failed', error: { errorClass: 'tool' } });
});

test('Scenario switches between two personas in sequence', async () => {
  const sessionsPath = mkdtempSync(join(tmpdir(), 'basis-sessions-'));
  const result = await runScenario('personas-switch.spec.ts', runEnv(undefined, undefined, sessionsPath));

  expect(endOf(result)).toEqual({ basis: 1, type: 'end', status: 'passed' });
  expect(readdirSync(sessionsPath).sort()).toEqual(['antragsteller.json', 'sachbearbeiter.json']);
});

test('An undeclared persona is a tool error', async () => {
  const result = await runScenario('personas-undeclared.spec.ts', runEnv());

  expect(endOf(result)).toMatchObject({ status: 'failed', error: { errorClass: 'tool' } });
});

test('The sessions do not end up in the run result', async () => {
  const env = runEnv();
  const result = await runScenario('personas-switch.spec.ts', env);

  const cookie = JSON.parse(readFileSync(join(env.BASIS_SESSIONS_PATH, 'antragsteller.json'), 'utf8')).cookies[0].value;
  expect(JSON.stringify(result.lines)).not.toContain(cookie);
  expect(readdirSync(env.BASIS_RUN_PATH)).toEqual([]);
});

test('Example scenario registers the undo entry before it continues', async () => {
  const received: { url?: string; auth?: string; body: string }[] = [];
  const backend = createServer((req, res) => {
    let body = '';
    req.on('data', (d) => (body += d));
    req.on('end', () => {
      received.push({ url: req.url, auth: req.headers.authorization, body });
      res.writeHead(204).end();
    });
  });
  await new Promise<void>((resolve) => backend.listen(0, '127.0.0.1', resolve));
  const port = (backend.address() as { port: number }).port;

  try {
    const result = await runScenario('undo.spec.ts', {
      ...runEnv(),
      BASIS_LOOPBACK_URL: `http://127.0.0.1:${port}`,
      BASIS_RUN_TOKEN: 'secret-token',
    });

    expect(endOf(result)).toEqual({ basis: 1, type: 'end', status: 'passed' });
    expect(received).toEqual([
      {
        url: '/internal/runs/run-test/undo',
        auth: 'Bearer secret-token',
        body: JSON.stringify({
          basis: 1,
          objectType: 'antrag',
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

test('If registerUndo fails, the scenario fails as a tool error', async () => {
  const result = await runScenario('undo.spec.ts', { ...runEnv(), BASIS_LOOPBACK_URL: 'http://127.0.0.1:1', BASIS_RUN_TOKEN: 'x' });

  expect(endOf(result)).toMatchObject({ status: 'failed', error: { errorClass: 'tool' } });
});

async function withLoopback<T>(fn: (env: Record<string, string>, results: Record<string, string>[]) => Promise<T>): Promise<T> {
  const results: Record<string, string>[] = [];
  const backend = createServer((req, res) => {
    let body = '';
    req.on('data', (d) => (body += d));
    req.on('end', () => {
      results.push(JSON.parse(body));
      res.writeHead(204).end();
    });
  });
  await new Promise<void>((resolve) => backend.listen(0, '127.0.0.1', resolve));
  const port = (backend.address() as { port: number }).port;
  try {
    return await fn({ BASIS_LOOPBACK_URL: `http://127.0.0.1:${port}`, BASIS_RUN_TOKEN: 'secret-token' }, results);
  } finally {
    backend.close();
  }
}

test('Example scenario in data mode ends at dataReady against the dummy app', async () => {
  await withLoopback(async (loopback, results) => {
    const result = await runScenario('data-dummy-app.spec.ts', { ...runEnv(), ...loopback, BASIS_DATA_MODE: '1' });

    expect(endOf(result)).toEqual({ basis: 1, type: 'end', status: 'passed' });
    expect(result.exitCode).toBe(0);
    expect(result.events.filter((e) => e.type === 'step').map((e) => (e as { name: string }).name)).not.toContain(
      'Startseite zeigt den Benutzer',
    );
    expect(results.map((e) => `${e.kind}:${e.value}`)).toEqual(['login:antragsteller', `link:${environment.appUrl}`]);
  });
});

test('Example scenario with data mode runs to the end in normal mode', async () => {
  await withLoopback(async (loopback) => {
    const result = await runScenario('data-dummy-app.spec.ts', { ...runEnv(), ...loopback });

    expect(endOf(result)).toEqual({ basis: 1, type: 'end', status: 'passed' });
    expect(result.events.filter((e) => e.type === 'step').map((e) => (e as { name: string }).name)).toContain(
      'Startseite zeigt den Benutzer',
    );
  });
});
