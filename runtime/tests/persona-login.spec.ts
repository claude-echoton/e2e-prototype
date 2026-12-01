import { test, expect } from '@playwright/test';
import { mkdtempSync, readFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { loginPersona } from '../src/index.js';
import { startEnvironment, type Environment } from './support/environment.js';

// Seam test against the dummy app, see README "Test-Konventionen".
let environment: Environment;

test.beforeAll(async () => {
  environment = await startEnvironment();
});

test.afterAll(async () => {
  await environment?.stop();
});

test('Persona signs in to the dummy app through Keycloak', async ({ browser }) => {
  const sessionPath = join(mkdtempSync(join(tmpdir(), 'basis-sessions-')), 'antragsteller.json');

  await loginPersona(browser, {
    loginUrl: `${environment.appUrl}/login`,
    username: 'antragsteller',
    password: 'geheim-antragsteller',
    sessionPath,
  });

  expect(JSON.parse(readFileSync(sessionPath, 'utf8')).cookies.length).toBeGreaterThan(0);

  const context = await browser.newContext({ storageState: sessionPath });
  const page = await context.newPage();
  await page.goto(environment.appUrl);
  await expect(page.locator('#benutzer')).toHaveText('Angemeldet als antragsteller');
  await context.close();
});
