import { test, runConfig } from '../src/index.js';

test('Selector does not exist', async ({ page }) => {
  await page.goto(runConfig().appUrl);
  await page.locator('#gibt-es-nicht').click({ timeout: 500 });
});
