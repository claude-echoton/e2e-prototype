import { test, expect } from '../src/index.js';

test('Seite zeigt etwas anderes', async ({ page }) => {
  await page.setContent('<h1 id="titel">Ist</h1>');
  await expect(page.locator('#titel')).toHaveText('Soll', { timeout: 500 });
});
