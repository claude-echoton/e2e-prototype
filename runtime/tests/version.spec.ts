import { readFileSync } from 'node:fs';
import { test, expect } from '@playwright/test';
import { RUNTIME_VERSION } from '../src/index.js';

// Modul-Seam-Test, siehe README "Test-Konventionen".
test('RUNTIME_VERSION ist eine SemVer-Version', () => {
  expect(RUNTIME_VERSION).toMatch(/^\d+\.\d+\.\d+$/);
});

// Das Backend liest die Runtime-Version aus package.json und prüft das Manifest dagegen.
test('RUNTIME_VERSION stimmt mit der package.json überein', () => {
  const paket = JSON.parse(readFileSync(new URL('../package.json', import.meta.url), 'utf8')) as { version: string };
  expect(RUNTIME_VERSION).toBe(paket.version);
});
