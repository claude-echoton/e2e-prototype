import { defineConfig } from '@playwright/test';

export default defineConfig({
  testDir: 'tests',
  reporter: 'list',
  timeout: 120_000,
  workers: 1,
  use: { headless: true },
});
