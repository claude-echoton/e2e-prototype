import { defineConfig } from '@playwright/test';

/**
 * Playwright configuration for runs under the Basis: screenshots and trace only on failure,
 * switched off with `BASIS_ARTIFACTS=off`.
 */
const record = process.env.BASIS_ARTIFACTS !== 'off';

export default defineConfig({
  // The backend starts the child process in the package directory
  testDir: process.cwd(),
  use: {
    screenshot: record ? 'only-on-failure' : 'off',
    trace: record ? 'retain-on-failure' : 'off',
  },
});
