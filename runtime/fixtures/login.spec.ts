import { test, expect, step, signIn, runConfig } from '../src/index.js';

test('Persona signs in', async ({ browser }) => {
  const sessionPath = await step('Als antragsteller anmelden', () => signIn(browser, 'antragsteller'));
  await step('Startseite zeigt den Benutzer', async () => {
    const context = await browser.newContext({ storageState: sessionPath });
    const page = await context.newPage();
    await page.goto(runConfig().appUrl);
    await expect(page.locator('#benutzer')).toHaveText('Angemeldet als antragsteller');
    await context.close();
  });
});
