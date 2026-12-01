import { test, personas } from '../src/index.js';

test('Persona ohne Deklaration', async ({ browser }) => {
  const p = await personas(browser, ['antragsteller']);
  await p.als('sachbearbeiter', async () => {});
});
