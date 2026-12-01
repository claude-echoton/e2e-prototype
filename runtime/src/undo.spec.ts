import { test } from '@playwright/test';
import { readFile } from 'node:fs/promises';
import { personas, type Personas } from './sign-in.js';
import { reportToBackend } from './loopback.js';
import { step } from './step.js';
import { requiredPersonas, runUndo, loadHandlerFromPackage, type UndoRunLogEntry } from './undo.js';

function required(name: string): string {
  const value = process.env[name];
  if (!value) throw new Error(`Umgebungsvariable ${name} fehlt: Der Undo-Lauf läuft nicht unter der Basis`);
  return value;
}

/** The undo run (ADR 0002): reads the run log, signs the personas in and calls `check` and `undo` of the package for each entry. */
test('Undo', async ({ browser }) => {
  const entries = JSON.parse(await readFile(required('BASIS_UNDO_RUN_LOG'), 'utf8')) as UndoRunLogEntry[];
  const names = requiredPersonas(entries);
  // Without a login of a required persona no compensating action runs: the run fails as an environment error, all entries stay open
  const sessions: Personas | undefined = names.length > 0 ? await step('Personas anmelden', () => personas(browser, names)) : undefined;

  const summary = await runUndo(entries, {
    loadHandler: loadHandlerFromPackage(required('BASIS_PACKAGE_PATH')),
    context: (e) => ({
      objectType: e.objectType,
      id: e.id,
      params: e.params,
      as: (persona, action) => {
        if (!sessions) throw new Error(`Persona '${persona}' fehlt: params.persona des Eintrags nennt sie nicht`);
        return sessions.as(persona, action);
      },
    }),
    report: (e, status, message) =>
      reportToBackend({ basis: 1, type: 'undo-result', nr: e.nr, objectType: e.objectType, id: e.id, status, ...(message ? { message } : {}) }),
    step,
  });

  if (summary.failed.length > 0) {
    const f = summary.failed.map((x) => `${x.objectType} ${x.id}: ${x.message}`).join('; ');
    throw new Error(`${summary.failed.length} Objekte nicht zurückgebaut (${f})`);
  }
});
