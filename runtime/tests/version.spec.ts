import { test, expect } from '@playwright/test';
import { RUNTIME_VERSION } from '../src/index.js';

// Modul-Seam-Test, siehe README "Test-Konventionen".
test('RUNTIME_VERSION ist eine SemVer-Version', () => {
  expect(RUNTIME_VERSION).toMatch(/^\d+\.\d+\.\d+$/);
});
