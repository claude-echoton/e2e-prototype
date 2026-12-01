import { defineConfig } from '@playwright/test';

/**
 * Playwright-Konfiguration für Läufe unter der Basis: Screenshots und Trace nur bei Fehlschlag,
 * mit `BASIS_ARTEFAKTE=aus` abgeschaltet.
 */
const aufzeichnen = process.env.BASIS_ARTEFAKTE !== 'aus';

export default defineConfig({
  // Das Backend startet den Kindprozess im Paketverzeichnis
  testDir: process.cwd(),
  use: {
    screenshot: aufzeichnen ? 'only-on-failure' : 'off',
    trace: aufzeichnen ? 'retain-on-failure' : 'off',
  },
});
