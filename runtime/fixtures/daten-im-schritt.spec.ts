import { test, schritt, dataReady } from '../src/index.js';

test('dataReady im Schritt', async () => {
  await schritt('Anlegen', async () => {
    dataReady();
  });
});
