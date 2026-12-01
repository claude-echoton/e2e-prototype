import { test, expect, schritt, anmelden, dataReady, reportResult, laufKonfiguration } from '../src/index.js';

test('Persona anmelden und Daten bereitstellen', async ({ browser }) => {
  const sessionPfad = await schritt('Als antragsteller anmelden', () => anmelden(browser, 'antragsteller'));
  const appUrl = laufKonfiguration().appUrl;
  await reportResult({ art: 'login', name: 'Antragsteller', wert: 'antragsteller' });
  await reportResult({ art: 'link', name: 'Startseite der App', wert: appUrl });
  dataReady();
  await schritt('Startseite zeigt den Benutzer', async () => {
    const kontext = await browser.newContext({ storageState: sessionPfad });
    const seite = await kontext.newPage();
    await seite.goto(appUrl);
    await expect(seite.locator('#benutzer')).toHaveText('Angemeldet als antragsteller');
    await kontext.close();
  });
});
