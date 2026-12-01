import { existsSync, rmSync } from 'node:fs';
import type { UndoContext } from '../../../src/index.js';

// "Objekt" ist eine Datei, deren Pfad im Protokoll steht: check prüft den Zustand, undo löscht sie.
export function check({ params }: UndoContext) {
  return existsSync(String(params.datei)) ? true : { ok: false, hint: 'Datei existiert nicht mehr' };
}

export function undo({ params }: UndoContext) {
  rmSync(String(params.datei));
}
