import { test, expect, step, signIn, runConfig } from '../src/index.js';

test('Persona meldet sich an', async ({ browser }) => {
  const sessionPath = await step('Als antragsteller anmelden', () => signIn(browser, 'antragsteller'));
  await step('Startseite zeigt den Benutzer', async () => {
    const kontext = await browser.newContext({ storageState: sessionPath });
    const seite = await kontext.newPage();
    await seite.goto(runConfig().appUrl);
    await expect(seite.locator('#benutzer')).toHaveText('Angemeldet als antragsteller');
    await kontext.close();
  });
});
