import { test, signIn } from '../src/index.js';

test('Unknown persona', async ({ browser }) => {
  await signIn(browser, 'gibt-es-nicht');
});
