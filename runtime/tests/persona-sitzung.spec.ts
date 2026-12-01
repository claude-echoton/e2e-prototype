import { test, expect } from '@playwright/test';
import { mkdtempSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { stelleSitzungSicher } from '../src/index.js';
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
    benutzername: 'antragsteller',
    passwort,
    sessionPfad: join(verzeichnis, 'antragsteller.json'),
  };
}

test('Die erste Anmeldung speichert die Session nur für den Benutzer lesbar', async ({ browser }) => {
  const o = optionen();

  const sitzung = await stelleSitzungSicher(browser, o);

  expect(sitzung.neuAngemeldet).toBe(true);
  expect(statSync(o.sessionPfad).mode & 0o777).toBe(0o600);
  expect(statSync(join(o.sessionPfad, '..')).mode & 0o777).toBe(0o700);
});

test('Eine gültige Session wird ohne neuen Login wiederverwendet', async ({ browser }) => {
  const o = optionen();
  await stelleSitzungSicher(browser, o);
  const vorher = readFileSync(o.sessionPfad, 'utf8');

  // Mit falschem Passwort würde ein neuer Login scheitern
  const sitzung = await stelleSitzungSicher(browser, { ...o, passwort: 'falsch' });

  expect(sitzung.neuAngemeldet).toBe(false);
  expect(readFileSync(o.sessionPfad, 'utf8')).toBe(vorher);
});

test('Eine abgelaufene Session führt zu einem neuen Login', async ({ browser }) => {
  const o = optionen();
  await stelleSitzungSicher(browser, o);
  const zustand = JSON.parse(readFileSync(o.sessionPfad, 'utf8'));
  for (const c of zustand.cookies) c.value = 'abgelaufen';
  writeFileSync(o.sessionPfad, JSON.stringify(zustand));

  const sitzung = await stelleSitzungSicher(browser, o);

  expect(sitzung.neuAngemeldet).toBe(true);
  expect(readFileSync(o.sessionPfad, 'utf8')).not.toContain('abgelaufen');
  expect(statSync(o.sessionPfad).mode & 0o777).toBe(0o600);
});

test('Eine unlesbare Session-Datei führt zu einem neuen Login', async ({ browser }) => {
  const o = optionen();
  await stelleSitzungSicher(browser, o);
  writeFileSync(o.sessionPfad, 'kein json');

  const sitzung = await stelleSitzungSicher(browser, o);

  expect(sitzung.neuAngemeldet).toBe(true);
  expect(JSON.parse(readFileSync(o.sessionPfad, 'utf8')).cookies.length).toBeGreaterThan(0);
});

test('Die Session-Datei enthält nur Cookies und Origins, kein Passwort', async ({ browser }) => {
  const o = optionen();
  await stelleSitzungSicher(browser, o);

  const zustand = JSON.parse(readFileSync(o.sessionPfad, 'utf8'));
  expect(Object.keys(zustand).sort()).toEqual(['cookies', 'origins']);
  expect(JSON.stringify(zustand)).not.toContain(o.passwort);
});
