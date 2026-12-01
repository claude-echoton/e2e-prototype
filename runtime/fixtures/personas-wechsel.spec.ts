import { test, expect, schritt, personas, laufKonfiguration } from '../src/index.js';

test('Antragsteller und Sachbearbeiter wechseln im Szenario', async ({ browser }) => {
  const p = await schritt('Personas bereitstellen', () => personas(browser, ['antragsteller', 'sachbearbeiter']));
  const appUrl = laufKonfiguration().appUrl;
  for (const name of ['antragsteller', 'sachbearbeiter', 'antragsteller']) {
    await schritt(`Als ${name} die Startseite öffnen`, () =>
      p.als(name, async (seite) => {
        await seite.goto(appUrl);
        await expect(seite.locator('#benutzer')).toHaveText(`Angemeldet als ${name}`);
      }),
    );
  }
});
