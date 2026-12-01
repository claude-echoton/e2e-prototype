import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import type { RunEvent } from '../../src/index.js';

const RUNTIME = fileURLToPath(new URL('../..', import.meta.url));
const CLI = `${RUNTIME}node_modules/@playwright/test/cli.js`;
const REPORTER = `${RUNTIME}src/reporter.ts`;

export interface RunResult {
  exitCode: number | null;
  events: RunEvent[];
  lines: string[];
}

/** Starts a fixture scenario like the backend: child process with Playwright Test, reporter on stdout, configuration via env. */
export function runScenario(fixture: string | undefined, env: Record<string, string> = {}, extraArgs: string[] = []): Promise<RunResult> {
  return new Promise((resolve, error) => {
    const childEnv: Record<string, string> = {
      PATH: process.env.PATH ?? '',
      HOME: process.env.HOME ?? '',
      ...(process.env.NODE_V8_COVERAGE ? { NODE_V8_COVERAGE: process.env.NODE_V8_COVERAGE } : {}),
      ...env,
    };
    const child = spawn('node', [CLI, 'test', `--reporter=${REPORTER}`, '--workers=1', ...extraArgs, ...(fixture ? [fixture] : [])], {
      cwd: `${RUNTIME}fixtures`,
      env: childEnv,
    });
    let output = '';
    child.stdout.on('data', (d) => (output += d));
    child.stderr.on('data', () => {});
    child.on('error', error);
    child.on('close', (exitCode) => {
      const lines = output.split('\n').filter((z) => z.trim());
      const events = lines
        .filter((z) => z.startsWith('{"basis"'))
        .map((z) => JSON.parse(z) as RunEvent);
      resolve({ exitCode, events, lines });
    });
  });
}

export function endOf(result: RunResult) {
  const e = result.events.filter((x) => x.type === 'end');
  return e[e.length - 1];
}
