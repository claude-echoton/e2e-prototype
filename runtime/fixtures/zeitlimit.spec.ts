import { test } from '../src/index.js';

test('Dauert zu lange', async () => {
  await new Promise((fertig) => setTimeout(fertig, 30_000));
});
