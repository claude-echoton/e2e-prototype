import { test, signIn } from '../src/index.js';

test('Unbekannte Persona', async ({ browser }) => {
  await signIn(browser, 'gibt-es-nicht');
});
