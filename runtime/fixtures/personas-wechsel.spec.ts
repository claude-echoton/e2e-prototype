import { test, expect, step, personas, runConfig } from '../src/index.js';

test('Antragsteller und Sachbearbeiter wechseln im Szenario', async ({ browser }) => {
  const p = await step('Personas bereitstellen', () => personas(browser, ['antragsteller', 'sachbearbeiter']));
  const appUrl = runConfig().appUrl;
  for (const name of ['antragsteller', 'sachbearbeiter', 'antragsteller']) {
    await step(`Als ${name} die Startseite öffnen`, () =>
      p.as(name, async (seite) => {
        await seite.goto(appUrl);
        await expect(seite.locator('#benutzer')).toHaveText(`Angemeldet als ${name}`);
      }),
    );
  }
});
