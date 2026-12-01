import { test, expect, schritt } from '../src/index.js';

test('Vertrag', async () => {
  await schritt('Antrag anlegen', async () => {
    console.log('Antrag 4711 angelegt');
  });
  await schritt('Status prüfen', async () => {
    expect('offen').toBe('genehmigt');
  });
});
