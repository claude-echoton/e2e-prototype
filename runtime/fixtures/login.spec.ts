import { test, expect, schritt, anmelden, laufKonfiguration } from '../src/index.js';

test('Persona meldet sich an', async ({ browser }) => {
  const sessionPfad = await schritt('Als antragsteller anmelden', () => anmelden(browser, 'antragsteller'));
  await schritt('Startseite zeigt den Benutzer', async () => {
    const kontext = await browser.newContext({ storageState: sessionPfad });
    const seite = await kontext.newPage();
    await seite.goto(laufKonfiguration().appUrl);
    await expect(seite.locator('#benutzer')).toHaveText('Angemeldet als antragsteller');
    await kontext.close();
  });
});
