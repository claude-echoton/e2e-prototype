import { test, expect } from '@playwright/test';
import { mkdtempSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { ensureSession } from '../src/index.js';
import { startEnvironment, type Environment } from './support/environment.js';

// Seam against the dummy app.
let environment: Environment;

test.beforeAll(async () => {
  environment = await startEnvironment();
});

test.afterAll(async () => {
  await environment?.stop();
});

function options(password = 'geheim-antragsteller') {
  const directory = join(mkdtempSync(join(tmpdir(), 'basis-sessions-')), 'sessions');
  return {
    loginUrl: environment.appUrl,
    username: 'antragsteller',
    password: password,
    sessionPath: join(directory, 'antragsteller.json'),
  };
}

test('The first sign-in stores the session readable only by the user', async ({ browser }) => {
  const o = options();

  const session = await ensureSession(browser, o);

  expect(session.newlySignedIn).toBe(true);
  expect(statSync(o.sessionPath).mode & 0o777).toBe(0o600);
  expect(statSync(join(o.sessionPath, '..')).mode & 0o777).toBe(0o700);
});

test('A valid session is reused without a new login', async ({ browser }) => {
  const o = options();
  await ensureSession(browser, o);
  const vorher = readFileSync(o.sessionPath, 'utf8');

  // With a wrong password a new login would fail
  const session = await ensureSession(browser, { ...o, password: 'wrong' });

  expect(session.newlySignedIn).toBe(false);
  expect(readFileSync(o.sessionPath, 'utf8')).toBe(vorher);
});

test('An expired session leads to a new login', async ({ browser }) => {
  const o = options();
  await ensureSession(browser, o);
  const state = JSON.parse(readFileSync(o.sessionPath, 'utf8'));
  for (const c of state.cookies) c.value = 'expired';
  writeFileSync(o.sessionPath, JSON.stringify(state));

  const session = await ensureSession(browser, o);

  expect(session.newlySignedIn).toBe(true);
  expect(readFileSync(o.sessionPath, 'utf8')).not.toContain('expired');
  expect(statSync(o.sessionPath).mode & 0o777).toBe(0o600);
});

test('An unreadable session file leads to a new login', async ({ browser }) => {
  const o = options();
  await ensureSession(browser, o);
  writeFileSync(o.sessionPath, 'not json');

  const session = await ensureSession(browser, o);

  expect(session.newlySignedIn).toBe(true);
  expect(JSON.parse(readFileSync(o.sessionPath, 'utf8')).cookies.length).toBeGreaterThan(0);
});

test('The session file contains only cookies and origins, no password', async ({ browser }) => {
  const o = options();
  await ensureSession(browser, o);

  const state = JSON.parse(readFileSync(o.sessionPath, 'utf8'));
  expect(Object.keys(state).sort()).toEqual(['cookies', 'origins']);
  expect(JSON.stringify(state)).not.toContain(o.password);
});
