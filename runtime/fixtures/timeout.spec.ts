import { test } from '../src/index.js';

test('Takes too long', async () => {
  await new Promise((resolve) => setTimeout(resolve, 30_000));
});
