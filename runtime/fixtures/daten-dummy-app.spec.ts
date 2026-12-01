import { test, expect, step, signIn, dataReady, reportResult, runConfig } from '../src/index.js';

test('Persona anmelden und Daten bereitstellen', async ({ browser }) => {
  const sessionPath = await step('Als antragsteller anmelden', () => signIn(browser, 'antragsteller'));
  const appUrl = runConfig().appUrl;
  await reportResult({ kind: 'login', name: 'Antragsteller', value: 'antragsteller' });
  await reportResult({ kind: 'link', name: 'Startseite der App', value: appUrl });
  dataReady();
  await step('Startseite zeigt den Benutzer', async () => {
    const kontext = await browser.newContext({ storageState: sessionPath });
    const seite = await kontext.newPage();
    await seite.goto(appUrl);
    await expect(seite.locator('#benutzer')).toHaveText('Angemeldet als antragsteller');
    await kontext.close();
  });
});
