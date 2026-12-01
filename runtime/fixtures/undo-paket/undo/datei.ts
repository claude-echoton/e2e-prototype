import { existsSync, rmSync } from 'node:fs';
import type { UndoKontext } from '../../../src/index.js';

// "Objekt" ist eine Datei, deren Pfad im Protokoll steht: check prüft den Zustand, undo löscht sie.
export function check({ params }: UndoKontext) {
  return existsSync(String(params.datei)) ? true : { ok: false, hinweis: 'Datei existiert nicht mehr' };
}

export function undo({ params }: UndoKontext) {
  rmSync(String(params.datei));
}
