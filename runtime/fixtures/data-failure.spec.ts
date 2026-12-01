import { test, expect, dataReady } from '../src/index.js';

test('Expectation fails before dataReady', async () => {
  expect(1).toBe(2);
  dataReady();
});
