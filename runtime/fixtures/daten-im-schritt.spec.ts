import { test, step, dataReady } from '../src/index.js';

test('dataReady im Schritt', async () => {
  await step('Anlegen', async () => {
    dataReady();
  });
});
