import { readFileSync } from 'node:fs';
import { test, expect } from '@playwright/test';
import { RUNTIME_VERSION } from '../src/index.js';

// Module seam test, see README "Test-Konventionen".
test('RUNTIME_VERSION is a SemVer version', () => {
  expect(RUNTIME_VERSION).toMatch(/^\d+\.\d+\.\d+$/);
});

// The backend reads the runtime version from package.json and checks the manifest against it.
test('RUNTIME_VERSION matches package.json', () => {
  const pkg = JSON.parse(readFileSync(new URL('../package.json', import.meta.url), 'utf8')) as { version: string };
  expect(RUNTIME_VERSION).toBe(pkg.version);
});
