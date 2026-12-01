import { test, expect } from '@playwright/test';
import { mkdtempSync, readdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { fuehreAus } from './support/lauf.js';

// Seam: Screenshots und Trace nur bei Fehlschlag, per BASIS_ARTEFAKTE abschaltbar.
const KONFIG = fileURLToPath(new URL('../src/playwright.config.ts', import.meta.url));

function dateien(verzeichnis: string): string[] {
  return readdirSync(verzeichnis, { recursive: true, encoding: 'utf8' });
}

async function lauf(fixture: string, artefakte: 'an' | 'aus') {
  const ausgabe = mkdtempSync(join(tmpdir(), 'basis-artefakte-'));
  const ergebnis = await fuehreAus(fixture, { BASIS_ARTEFAKTE: artefakte }, [`--config=${KONFIG}`, `--output=${ausgabe}`]);
  return { ergebnis, dateien: dateien(ausgabe) };
}

test('Fehlschlag hinterlässt Screenshot und Trace', async () => {
  const { ergebnis, dateien } = await lauf('artefakte-fehler.spec.ts', 'an');

  expect(ergebnis.exitCode).not.toBe(0);
  expect(dateien.some((d) => d.endsWith('.png'))).toBe(true);
  expect(dateien.some((d) => d.endsWith('trace.zip'))).toBe(true);
});

test('Ein bestandener Lauf hinterlässt keine Artefakte', async () => {
  const { ergebnis, dateien } = await lauf('artefakte-erfolg.spec.ts', 'an');

  expect(ergebnis.exitCode).toBe(0);
  expect(dateien.filter((d) => d.endsWith('.png') || d.endsWith('.zip'))).toEqual([]);
});

test('Abgeschaltet entstehen auch bei Fehlschlag keine Artefakte', async () => {
  const { ergebnis, dateien } = await lauf('artefakte-fehler.spec.ts', 'aus');

  expect(ergebnis.exitCode).not.toBe(0);
  expect(dateien.filter((d) => d.endsWith('.png') || d.endsWith('.zip'))).toEqual([]);
});
