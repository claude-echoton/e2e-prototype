import { test, expect } from '../src/index.js';

test('Page shows the expected content', async ({ page }) => {
  await page.setContent('<h1 id="title">Soll</h1>');
  await expect(page.locator('#title')).toHaveText('Soll');
});
