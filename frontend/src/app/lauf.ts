export type LaufStatus = 'waiting' | 'running' | 'passed' | 'failed';
export type Fehlerklasse = 'assertion' | 'environment' | 'tool' | 'abort';

export type LaufModus = 'run' | 'undo';
export type UndoStatus = 'open' | 'reverted' | 'skipped' | 'failed' | 'discarded';

export interface Lauf {
  id: string;
  scenarioId: string;
  scenarioVersion: string | null;
  packageVersion: string;
  name: string | null;
  dataMode: boolean;
  status: LaufStatus;
  errorClass: Fehlerklasse | null;
  errorMessage: string | null;
  createdAt: string;
  startedAt: string | null;
  finishedAt: string | null;
  mode: LaufModus;
  /** Beim Undo-Lauf der Lauf, dessen Protokoll zurückgebaut wird. */
  undoOf: string | null;
}

/** Ein Lauf mit Undo-Einträgen, die noch offen sind (nie zurückgebaut oder fehlgeschlagen). */
export interface OffenerUndo {
  run: Lauf;
  open: number;
}

export interface Warteschlange {
  current: Lauf | null;
  waiting: Lauf[];
}

export interface LaufEreignis {
  typ: string;
  daten: Record<string, unknown>;
}

export interface SchrittAnsicht {
  name: string;
  status: 'running' | 'ok' | 'error';
  durationMs?: number;
}

/** Ein vom Lauf angelegtes Objekt aus dem Lauf-Protokoll. */
export interface ObjektAnsicht {
  nr: number;
  typ: string;
  id: string;
  /** Fehlt, solange das Protokoll noch nicht geladen ist: Der Eintrag gilt dann als offen. */
  status?: UndoStatus;
  meldung?: string | null;
}

export interface ProtokollEintrag {
  nr: number;
  objectType: string;
  id: string;
  status: UndoStatus;
  message: string | null;
}

export function ausProtokoll(eintraege: ProtokollEintrag[]): ObjektAnsicht[] {
  return eintraege.map((e) => ({ nr: e.nr, typ: e.objectType, id: e.id, status: e.status, meldung: e.message }));
}

/** Objekte, die ein Undo noch zurückbauen würde. */
export function offeneObjekte(objekte: ObjektAnsicht[]): ObjektAnsicht[] {
  return objekte.filter((o) => o.status === undefined || o.status === 'open' || o.status === 'failed');
}

/** Eine ID, ein Login oder ein Link, den das Szenario mit reportResult gemeldet hat. */
export interface ErgebnisAnsicht {
  kind: 'id' | 'login' | 'link';
  name: string;
  value: string;
}

export interface LaufVerlauf {
  status: LaufStatus;
  fehlerklasse: Fehlerklasse | null;
  fehlermeldung: string | null;
  schritte: SchrittAnsicht[];
  log: string[];
  objekte: ObjektAnsicht[];
  ergebnisse: ErgebnisAnsicht[];
}

export const START_VERLAUF: LaufVerlauf = {
  status: 'waiting',
  fehlerklasse: null,
  fehlermeldung: null,
  schritte: [],
  log: [],
  objekte: [],
  ergebnisse: [],
};

export function istWebLink(wert: string): boolean {
  return /^https?:\/\//i.test(wert);
}

export function istBeendet(status: LaufStatus): boolean {
  return status === 'passed' || status === 'failed';
}

/** Unbekannte Ereignistypen bleiben ohne Wirkung. */
export function wendeAn(verlauf: LaufVerlauf, ereignis: LaufEreignis): LaufVerlauf {
  const d = ereignis.daten;
  switch (ereignis.typ) {
    case 'status':
      return {
        ...verlauf,
        status: d['status'] as LaufStatus,
        fehlerklasse: (d['errorClass'] as Fehlerklasse | undefined) ?? null,
        fehlermeldung: (d['errorMessage'] as string | undefined) ?? null,
      };
    case 'step': {
      const name = String(d['name']);
      const status = d['status'] === 'started' ? 'running' : (d['status'] as SchrittAnsicht['status']);
      const eintrag: SchrittAnsicht = { name, status, durationMs: d['durationMs'] as number | undefined };
      const index = verlauf.schritte.findIndex((s) => s.name === name && s.status === 'running');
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
      return { ...verlauf, objekte: [...verlauf.objekte, { nr, typ: String(d['objectType']), id: String(d['id']) }] };
    }
    case 'undo-result': {
      const nr = Number(d['nr']);
      const objekt: ObjektAnsicht = {
        nr,
        typ: String(d['objectType']),
        id: String(d['id']),
        status: d['status'] as UndoStatus,
        meldung: (d['message'] as string | undefined) ?? null,
      };
      const objekte = verlauf.objekte.filter((o) => o.nr !== nr);
      return { ...verlauf, objekte: [...objekte, objekt] };
    }
    case 'result':
      return {
        ...verlauf,
        ergebnisse: [
          ...verlauf.ergebnisse,
          { kind: d['kind'] as ErgebnisAnsicht['kind'], name: String(d['name']), value: String(d['value']) },
        ],
      };
    default:
      return verlauf;
  }
}

export const UNDO_STATUS_TEXT: Record<UndoStatus, string> = {
  open: 'offen',
  reverted: 'zurückgebaut',
  skipped: 'übersprungen mit Warnung',
  failed: 'fehlgeschlagen',
  discarded: 'verworfen',
};

export const STATUS_TEXT: Record<LaufStatus, string> = {
  waiting: 'wartet',
  running: 'läuft',
  passed: 'bestanden',
  failed: 'fehlgeschlagen',
};

export const FEHLERKLASSE_TEXT: Record<Fehlerklasse, string> = {
  assertion: 'Fachlicher Fehler (Erwartung nicht erfüllt)',
  environment: 'Umgebungsfehler (z. B. Zeitlimit, App nicht erreichbar)',
  tool: 'Fehler im Test-Tool',
  abort: 'Abbruch (vom Nutzer beendet)',
};

export const REPORT_HINWEIS =
  'Der Report enthält Logs, Screenshots und einen Trace aus der Testumgebung, also auch fachliche Daten. ' +
  'Bekannte Passwörter und der Zugang zum Tool sind maskiert. Restrisiko: Der Trace kann Session-Cookies und Tokens ' +
  'enthalten. Das Tool versendet nichts selbst: Laden Sie das ZIP herunter und hängen Sie es an die E-Mail an.';

export interface MailDaten {
  szenarioId: string;
  laufId: string;
  paketVersion: string;
  fehlerklasse: Fehlerklasse | null;
  fehlermeldung: string | null;
}

const MAX_MELDUNG_IN_MAIL = 500;

export function reportUrl(laufId: string): string {
  return `/api/runs/${encodeURIComponent(laufId)}/report`;
}

/** mailto-Link mit vorbefülltem Betreff und Text, der Empfänger bleibt ohne Support-Adresse leer. */
export function mailtoLink(empfaenger: string | null, daten: MailDaten): string {
  const betreff = `Fehlerreport: ${daten.szenarioId} (Lauf ${daten.laufId})`;
  const meldung = (daten.fehlermeldung ?? '').slice(0, MAX_MELDUNG_IN_MAIL);
  const text = [
    'Guten Tag,',
    '',
    daten.fehlerklasse === 'abort' ? 'ein Lauf wurde abgebrochen.' : 'ein Lauf ist fehlgeschlagen.',
    '',
    `Szenario: ${daten.szenarioId}`,
    `Lauf: ${daten.laufId}`,
    `Paketversion: ${daten.paketVersion}`,
    `Fehlerklasse: ${daten.fehlerklasse ? FEHLERKLASSE_TEXT[daten.fehlerklasse] : 'unbekannt'}`,
    `Fehlermeldung: ${meldung}`,
    '',
    'Bitte das heruntergeladene ZIP anhängen.',
  ].join('\n');
  return `mailto:${empfaenger ? encodeURIComponent(empfaenger).replace(/%40/g, '@') : ''}` +
    `?subject=${encodeURIComponent(betreff)}&body=${encodeURIComponent(text)}`;
}
