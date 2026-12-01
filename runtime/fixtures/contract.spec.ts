import { test, expect, step } from '../src/index.js';

test('Contract', async () => {
  await step('Antrag anlegen', async () => {
    console.log('Antrag 4711 angelegt');
  });
  await step('Status prüfen', async () => {
    expect('offen').toBe('genehmigt');
  });
});
