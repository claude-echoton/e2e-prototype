import { test, expect } from '@playwright/test';
import { mkdtempSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { ensureSession } from '../src/index.js';
import { startUmgebung, type Umgebung } from './support/umgebung.js';

// Seam gegen Dummy-App.
let umgebung: Umgebung;

test.beforeAll(async () => {
  umgebung = await startUmgebung();
});

test.afterAll(async () => {
  await umgebung?.stop();
});

function optionen(passwort = 'geheim-antragsteller') {
  const verzeichnis = join(mkdtempSync(join(tmpdir(), 'basis-sessions-')), 'sessions');
  return {
    loginUrl: umgebung.appUrl,
    username: 'antragsteller',
    password: passwort,
    sessionPath: join(verzeichnis, 'antragsteller.json'),
  };
}

test('Die erste Anmeldung speichert die Session nur für den Benutzer lesbar', async ({ browser }) => {
  const o = optionen();

  const sitzung = await ensureSession(browser, o);

  expect(sitzung.newlySignedIn).toBe(true);
  expect(statSync(o.sessionPath).mode & 0o777).toBe(0o600);
  expect(statSync(join(o.sessionPath, '..')).mode & 0o777).toBe(0o700);
});

test('Eine gültige Session wird ohne neuen Login wiederverwendet', async ({ browser }) => {
  const o = optionen();
  await ensureSession(browser, o);
  const vorher = readFileSync(o.sessionPath, 'utf8');

  // Mit falschem Passwort würde ein neuer Login scheitern
  const sitzung = await ensureSession(browser, { ...o, password: 'falsch' });

  expect(sitzung.newlySignedIn).toBe(false);
  expect(readFileSync(o.sessionPath, 'utf8')).toBe(vorher);
});

test('Eine abgelaufene Session führt zu einem neuen Login', async ({ browser }) => {
  const o = optionen();
  await ensureSession(browser, o);
  const zustand = JSON.parse(readFileSync(o.sessionPath, 'utf8'));
  for (const c of zustand.cookies) c.value = 'abgelaufen';
  writeFileSync(o.sessionPath, JSON.stringify(zustand));

  const sitzung = await ensureSession(browser, o);

  expect(sitzung.newlySignedIn).toBe(true);
  expect(readFileSync(o.sessionPath, 'utf8')).not.toContain('abgelaufen');
  expect(statSync(o.sessionPath).mode & 0o777).toBe(0o600);
});

test('Eine unlesbare Session-Datei führt zu einem neuen Login', async ({ browser }) => {
  const o = optionen();
  await ensureSession(browser, o);
  writeFileSync(o.sessionPath, 'kein json');

  const sitzung = await ensureSession(browser, o);

  expect(sitzung.newlySignedIn).toBe(true);
  expect(JSON.parse(readFileSync(o.sessionPath, 'utf8')).cookies.length).toBeGreaterThan(0);
});

test('Die Session-Datei enthält nur Cookies und Origins, kein Passwort', async ({ browser }) => {
  const o = optionen();
  await ensureSession(browser, o);

  const zustand = JSON.parse(readFileSync(o.sessionPath, 'utf8'));
  expect(Object.keys(zustand).sort()).toEqual(['cookies', 'origins']);
  expect(JSON.stringify(zustand)).not.toContain(o.password);
});
