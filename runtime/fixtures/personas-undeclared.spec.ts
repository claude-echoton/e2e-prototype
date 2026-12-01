import { test, personas } from '../src/index.js';

test('Persona without declaration', async ({ browser }) => {
  const p = await personas(browser, ['antragsteller']);
  await p.as('sachbearbeiter', async () => {});
});
