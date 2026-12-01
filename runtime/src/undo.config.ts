import { defineConfig } from '@playwright/test';
import { dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

/** Konfiguration des Undo-Laufs, die das Backend mit `--config` übergibt. Das Spec liegt in der Runtime, nicht im Paket. */
export default defineConfig({
  testDir: dirname(fileURLToPath(import.meta.url)),
  testMatch: /undo\.spec\.(ts|js)$/,
  workers: 1,
  retries: 0,
  use: { headless: true },
});
