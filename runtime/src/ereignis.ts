/** Version des Ereignis-Formats zwischen Runtime und Backend (ADR 0001). */
export const EREIGNIS_VERSION = 1;

export type Fehlerklasse = 'assertion' | 'umgebung' | 'tool';

export type Ereignis =
  | { basis: 1; typ: 'start' }
  | { basis: 1; typ: 'schritt'; name: string; status: 'gestartet' | 'ok' | 'fehler'; dauerMs?: number }
  | { basis: 1; typ: 'log'; quelle: 'stdout' | 'stderr'; text: string }
  | {
      basis: 1;
      typ: 'undo-ergebnis';
      nr: number;
      objektTyp: string;
      id: string;
      status: 'zurueckgebaut' | 'uebersprungen' | 'fehlgeschlagen';
      meldung?: string;
    }
  | { basis: 1; typ: 'ergebnis'; art: 'id' | 'login' | 'link'; name: string; wert: string }
  | { basis: 1; typ: 'ende'; status: 'bestanden' }
  | { basis: 1; typ: 'ende'; status: 'fehlgeschlagen'; fehler: { klasse: Fehlerklasse; nachricht: string } };

/** Eine JSON-Zeile des Reporters auf stdout. */
export function ereignisZeile(ereignis: Ereignis): string {
  return JSON.stringify(ereignis) + '\n';
}
