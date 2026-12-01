import { test, expect } from '@basis/runtime';

test('Seite zeigt eine andere Überschrift', async ({ page }) => {
  await page.setContent('<h1 id="title">Hallo</h1>');
  await expect(page.locator('#title')).toHaveText('Welt', { timeout: 2000 });
});
