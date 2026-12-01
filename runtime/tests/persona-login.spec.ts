import { test, expect } from '@playwright/test';
import { mkdtempSync, readFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { loginPersona } from '../src/index.js';
import { startUmgebung, type Umgebung } from './support/umgebung.js';

// Seam-Test gegen Dummy-App, siehe README "Test-Konventionen".
let umgebung: Umgebung;

test.beforeAll(async () => {
  umgebung = await startUmgebung();
});

test.afterAll(async () => {
  await umgebung?.stop();
});

test('Persona meldet sich über Keycloak an der Dummy-App an', async ({ browser }) => {
  const sessionPath = join(mkdtempSync(join(tmpdir(), 'basis-sessions-')), 'antragsteller.json');

  await loginPersona(browser, {
    loginUrl: `${umgebung.appUrl}/login`,
    username: 'antragsteller',
    password: 'geheim-antragsteller',
    sessionPath,
  });

  expect(JSON.parse(readFileSync(sessionPath, 'utf8')).cookies.length).toBeGreaterThan(0);

  const kontext = await browser.newContext({ storageState: sessionPath });
  const seite = await kontext.newPage();
  await seite.goto(umgebung.appUrl);
  await expect(seite.locator('#benutzer')).toHaveText('Angemeldet als antragsteller');
  await kontext.close();
});
