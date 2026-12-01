import { test } from '@playwright/test';
import { DATEN_BEREIT_MARKE, istDatenModus } from './datenmodus.js';
import { sendeAnLoopback } from './loopback.js';

export type ErgebnisArt = 'id' | 'login' | 'link';

/** Ein Ergebnis des Szenarios, das die UI nach dem Lauf anzeigt: eine ID, ein Login oder ein Link. */
export interface Ergebnis {
  art: ErgebnisArt;
  name: string;
  wert: string;
}

const MAX_TEXT = 500;
const ARTEN: readonly ErgebnisArt[] = ['id', 'login', 'link'];

/** Markiert das Ende der Datenanlage: Im Daten-Modus endet der Lauf hier erfolgreich, sonst läuft das Szenario weiter. */
export function dataReady(env: NodeJS.ProcessEnv = process.env): void {
  if (istDatenModus(env)) {
    test.skip(true, DATEN_BEREIT_MARKE);
  }
}

/** Meldet eine ID, einen Login oder einen Link für die UI. Kehrt nach der Antwort des Backends zurück und wirft bei Ablehnung. */
export function reportResult(ergebnis: Ergebnis, env: NodeJS.ProcessEnv = process.env): Promise<void> {
  if (!ARTEN.includes(ergebnis.art)) {
    return Promise.reject(new Error(`reportResult: 'art' muss id, login oder link sein`));
  }
  for (const feld of ['name', 'wert'] as const) {
    if (typeof ergebnis[feld] !== 'string' || ergebnis[feld].trim() === '') {
      return Promise.reject(new Error(`reportResult: '${feld}' muss ein nicht leerer Text sein`));
    }
  }
  if (ergebnis.name.length > MAX_TEXT || ergebnis.wert.length > MAX_TEXT) {
    return Promise.reject(new Error(`reportResult: 'name' und 'wert' dürfen höchstens ${MAX_TEXT} Zeichen lang sein`));
  }
  if (ergebnis.art === 'link' && !/^https?:\/\//i.test(ergebnis.wert)) {
    return Promise.reject(new Error(`reportResult: ein Link muss mit http:// oder https:// beginnen`));
  }
  return sendeAnLoopback(
    'ereignisse',
    { basis: 1, typ: 'ergebnis', art: ergebnis.art, name: ergebnis.name, wert: ergebnis.wert },
    env,
  );
}
