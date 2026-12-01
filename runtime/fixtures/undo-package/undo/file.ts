import { existsSync, rmSync } from 'node:fs';
import type { UndoContext } from '../../../src/index.js';

// The "object" is a file whose path is in the run log: check verifies the state, undo deletes it.
export function check({ params }: UndoContext) {
  return existsSync(String(params.file)) ? true : { ok: false, hint: 'Datei existiert nicht mehr' };
}

export function undo({ params }: UndoContext) {
  rmSync(String(params.file));
}
