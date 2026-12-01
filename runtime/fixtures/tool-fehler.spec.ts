import { test } from '../src/index.js';

test('Exception im Szenariocode', async () => {
  throw new Error('Kaputter Szenariocode');
});
