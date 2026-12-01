import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import type { Ereignis } from '../../src/index.js';

const RUNTIME = fileURLToPath(new URL('../..', import.meta.url));
const CLI = `${RUNTIME}node_modules/@playwright/test/cli.js`;
const REPORTER = `${RUNTIME}src/reporter.ts`;

export interface LaufErgebnis {
  exitCode: number | null;
  ereignisse: Ereignis[];
  zeilen: string[];
}

/** Startet ein Fixture-Szenario wie das Backend: Kindprozess mit Playwright Test, Reporter auf stdout, Konfiguration per Env. */
export function fuehreAus(fixture: string | undefined, env: Record<string, string> = {}, extraArgs: string[] = []): Promise<LaufErgebnis> {
  return new Promise((fertig, fehler) => {
    const kindEnv: Record<string, string> = {
      PATH: process.env.PATH ?? '',
      HOME: process.env.HOME ?? '',
      ...(process.env.NODE_V8_COVERAGE ? { NODE_V8_COVERAGE: process.env.NODE_V8_COVERAGE } : {}),
      ...env,
    };
    const kind = spawn('node', [CLI, 'test', `--reporter=${REPORTER}`, '--workers=1', ...extraArgs, ...(fixture ? [fixture] : [])], {
      cwd: `${RUNTIME}fixtures`,
      env: kindEnv,
    });
    let ausgabe = '';
    kind.stdout.on('data', (d) => (ausgabe += d));
    kind.stderr.on('data', () => {});
    kind.on('error', fehler);
    kind.on('close', (exitCode) => {
      const zeilen = ausgabe.split('\n').filter((z) => z.trim());
      const ereignisse = zeilen
        .filter((z) => z.startsWith('{"basis"'))
        .map((z) => JSON.parse(z) as Ereignis);
      fertig({ exitCode, ereignisse, zeilen });
    });
  });
}

export function ende(ergebnis: LaufErgebnis) {
  const e = ergebnis.ereignisse.filter((x) => x.typ === 'ende');
  return e[e.length - 1];
}
