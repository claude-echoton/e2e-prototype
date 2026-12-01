import { defineConfig } from '@playwright/test';
import { dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

/** Configuration of the undo run that the backend passes with `--config`. The spec lives in the runtime, not in the package. */
export default defineConfig({
  testDir: dirname(fileURLToPath(import.meta.url)),
  testMatch: /undo\.spec\.(ts|js)$/,
  workers: 1,
  retries: 0,
  use: { headless: true },
});
