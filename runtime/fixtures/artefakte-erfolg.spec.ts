import { test, expect } from '../src/index.js';

test('Seite zeigt das Erwartete', async ({ page }) => {
  await page.setContent('<h1 id="titel">Soll</h1>');
  await expect(page.locator('#titel')).toHaveText('Soll');
});
