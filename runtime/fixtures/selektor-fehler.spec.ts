import { test, runConfig } from '../src/index.js';

test('Selektor existiert nicht', async ({ page }) => {
  await page.goto(runConfig().appUrl);
  await page.locator('#gibt-es-nicht').click({ timeout: 500 });
});
