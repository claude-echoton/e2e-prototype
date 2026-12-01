export type LaufStatus = 'wartend' | 'laeuft' | 'bestanden' | 'fehlgeschlagen';
export type Fehlerklasse = 'assertion' | 'umgebung' | 'tool';

export interface Lauf {
  id: string;
  szenarioId: string;
  szenarioVersion: string | null;
  paketVersion: string;
  name: string | null;
  status: LaufStatus;
  fehlerklasse: Fehlerklasse | null;
  fehlermeldung: string | null;
  angelegtAm: string;
  gestartetAm: string | null;
  beendetAm: string | null;
}

export interface Warteschlange {
  aktuell: Lauf | null;
  wartend: Lauf[];
}

export interface LaufEreignis {
  typ: string;
  daten: Record<string, unknown>;
}

export interface SchrittAnsicht {
  name: string;
  status: 'laeuft' | 'ok' | 'fehler';
  dauerMs?: number;
}

/** Ein vom Lauf angelegtes Objekt aus dem Lauf-Protokoll. */
export interface ObjektAnsicht {
  nr: number;
  typ: string;
  id: string;
}

export interface LaufVerlauf {
  status: LaufStatus;
  fehlerklasse: Fehlerklasse | null;
  fehlermeldung: string | null;
  schritte: SchrittAnsicht[];
  log: string[];
  objekte: ObjektAnsicht[];
}

export const START_VERLAUF: LaufVerlauf = {
  status: 'wartend',
  fehlerklasse: null,
  fehlermeldung: null,
  schritte: [],
  log: [],
  objekte: [],
};

export function istBeendet(status: LaufStatus): boolean {
  return status === 'bestanden' || status === 'fehlgeschlagen';
}

/** Unbekannte Ereignistypen bleiben ohne Wirkung. */
export function wendeAn(verlauf: LaufVerlauf, ereignis: LaufEreignis): LaufVerlauf {
  const d = ereignis.daten;
  switch (ereignis.typ) {
    case 'status':
      return {
        ...verlauf,
        status: d['status'] as LaufStatus,
        fehlerklasse: (d['fehlerklasse'] as Fehlerklasse | undefined) ?? null,
        fehlermeldung: (d['fehlermeldung'] as string | undefined) ?? null,
      };
    case 'schritt': {
      const name = String(d['name']);
      const status = d['status'] === 'gestartet' ? 'laeuft' : (d['status'] as SchrittAnsicht['status']);
      const eintrag: SchrittAnsicht = { name, status, dauerMs: d['dauerMs'] as number | undefined };
      const index = verlauf.schritte.findIndex((s) => s.name === name && s.status === 'laeuft');
      const schritte = [...verlauf.schritte];
      if (index >= 0) {
        schritte[index] = eintrag;
      } else {
        schritte.push(eintrag);
      }
      return { ...verlauf, schritte };
    }
    case 'log':
      return { ...verlauf, log: [...verlauf.log, String(d['text'])] };
    case 'undo': {
      const nr = Number(d['nr']);
      if (verlauf.objekte.some((o) => o.nr === nr)) {
        return verlauf;
      }
      return { ...verlauf, objekte: [...verlauf.objekte, { nr, typ: String(d['objektTyp']), id: String(d['id']) }] };
    }
    default:
      return verlauf;
  }
}

export const STATUS_TEXT: Record<LaufStatus, string> = {
  wartend: 'wartet',
  laeuft: 'läuft',
  bestanden: 'bestanden',
  fehlgeschlagen: 'fehlgeschlagen',
};

export const FEHLERKLASSE_TEXT: Record<Fehlerklasse, string> = {
  assertion: 'Fachlicher Fehler (Erwartung nicht erfüllt)',
  umgebung: 'Umgebungsfehler (z. B. Zeitlimit, App nicht erreichbar)',
  tool: 'Fehler im Test-Tool',
};
