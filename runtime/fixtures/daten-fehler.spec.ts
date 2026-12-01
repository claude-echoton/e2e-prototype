import { test, expect, dataReady } from '../src/index.js';

test('Erwartung scheitert vor dataReady', async () => {
  expect(1).toBe(2);
  dataReady();
});
