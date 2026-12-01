import { test, expect } from '../src/index.js';

test('Page shows something else', async ({ page }) => {
  await page.setContent('<h1 id="title">Ist</h1>');
  await expect(page.locator('#title')).toHaveText('Soll', { timeout: 500 });
});
