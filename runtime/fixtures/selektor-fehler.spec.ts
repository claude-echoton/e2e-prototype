import { test, laufKonfiguration } from '../src/index.js';

test('Selektor existiert nicht', async ({ page }) => {
  await page.goto(laufKonfiguration().appUrl);
  await page.locator('#gibt-es-nicht').click({ timeout: 500 });
});
