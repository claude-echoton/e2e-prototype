import { test } from '../src/index.js';

test('Exception in scenario code', async () => {
  throw new Error('Kaputter Szenariocode');
});
