import { test, expect } from '@playwright/test';
import { mkdtempSync, readdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { runScenario } from './support/run.js';

// Seam: artifact policy of src/playwright.config.ts.
const CONFIG = fileURLToPath(new URL('../src/playwright.config.ts', import.meta.url));

function files(directory: string): string[] {
  return readdirSync(directory, { recursive: true, encoding: 'utf8' });
}

async function run(fixture: string, artifacts: 'on' | 'off') {
  const output = mkdtempSync(join(tmpdir(), 'basis-artifacts-'));
  const result = await runScenario(fixture, { BASIS_ARTIFACTS: artifacts }, [`--config=${CONFIG}`, `--output=${output}`]);
  return { result, files: files(output) };
}

test('A failure leaves a screenshot and a trace', async () => {
  const { result, files } = await run('artifacts-failure.spec.ts', 'on');

  expect(result.exitCode).not.toBe(0);
  expect(files.some((d) => d.endsWith('.png'))).toBe(true);
  expect(files.some((d) => d.endsWith('trace.zip'))).toBe(true);
});

test('A passed run leaves no artifacts', async () => {
  const { result, files } = await run('artifacts-success.spec.ts', 'on');

  expect(result.exitCode).toBe(0);
  expect(files.filter((d) => d.endsWith('.png') || d.endsWith('.zip'))).toEqual([]);
});

test('When switched off, even a failure leaves no artifacts', async () => {
  const { result, files } = await run('artifacts-failure.spec.ts', 'off');

  expect(result.exitCode).not.toBe(0);
  expect(files.filter((d) => d.endsWith('.png') || d.endsWith('.zip'))).toEqual([]);
});
