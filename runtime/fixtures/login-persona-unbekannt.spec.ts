import { test, anmelden } from '../src/index.js';

test('Unbekannte Persona', async ({ browser }) => {
  await anmelden(browser, 'gibt-es-nicht');
});
