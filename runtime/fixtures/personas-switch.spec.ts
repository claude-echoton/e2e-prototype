import { test, expect, step, personas, runConfig } from '../src/index.js';

test('Applicant and clerk switch within the scenario', async ({ browser }) => {
  const p = await step('Personas bereitstellen', () => personas(browser, ['antragsteller', 'sachbearbeiter']));
  const appUrl = runConfig().appUrl;
  for (const name of ['antragsteller', 'sachbearbeiter', 'antragsteller']) {
    await step(`Als ${name} die Startseite öffnen`, () =>
      p.as(name, async (page) => {
        await page.goto(appUrl);
        await expect(page.locator('#benutzer')).toHaveText(`Angemeldet als ${name}`);
      }),
    );
  }
});
