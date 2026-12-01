import { test, step, dataReady } from '../src/index.js';

test('dataReady inside a step', async () => {
  await step('Anlegen', async () => {
    dataReady();
  });
});
