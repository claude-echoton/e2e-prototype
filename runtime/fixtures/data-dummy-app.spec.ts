import { test, expect, step, signIn, dataReady, reportResult, runConfig } from '../src/index.js';

test('Sign persona in and provide data', async ({ browser }) => {
  const sessionPath = await step('Als antragsteller anmelden', () => signIn(browser, 'antragsteller'));
  const appUrl = runConfig().appUrl;
  await reportResult({ kind: 'login', name: 'Antragsteller', value: 'antragsteller' });
  await reportResult({ kind: 'link', name: 'Startseite der App', value: appUrl });
  dataReady();
  await step('Startseite zeigt den Benutzer', async () => {
    const context = await browser.newContext({ storageState: sessionPath });
    const page = await context.newPage();
    await page.goto(appUrl);
    await expect(page.locator('#benutzer')).toHaveText('Angemeldet als antragsteller');
    await context.close();
  });
});
