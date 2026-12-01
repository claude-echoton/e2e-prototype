export type LaufStatus = 'wartend' | 'laeuft' | 'bestanden' | 'fehlgeschlagen';
export type Fehlerklasse = 'assertion' | 'umgebung' | 'tool' | 'abbruch';

export type LaufModus = 'lauf' | 'undo';
export type UndoStatus = 'offen' | 'zurueckgebaut' | 'uebersprungen' | 'fehlgeschlagen' | 'verworfen';

export interface Lauf {
  id: string;
  szenarioId: string;
  szenarioVersion: string | null;
  paketVersion: string;
  name: string | null;
  datenModus: boolean;
  status: LaufStatus;
  fehlerklasse: Fehlerklasse | null;
  fehlermeldung: string | null;
  angelegtAm: string;
  gestartetAm: string | null;
  beendetAm: string | null;
  modus: LaufModus;
  /** Beim Undo-Lauf der Lauf, dessen Protokoll zurückgebaut wird. */
  undoVon: string | null;
}

/** Ein Lauf mit Undo-Einträgen, die noch offen sind (nie zurückgebaut oder fehlgeschlagen). */
export interface OffenerUndo {
  lauf: Lauf;
  offen: number;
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
  /** Fehlt, solange das Protokoll noch nicht geladen ist: Der Eintrag gilt dann als offen. */
  status?: UndoStatus;
  meldung?: string | null;
}

export interface ProtokollEintrag {
  nr: number;
  typ: string;
  id: string;
  status: UndoStatus;
  meldung: string | null;
}

export function ausProtokoll(eintraege: ProtokollEintrag[]): ObjektAnsicht[] {
  return eintraege.map((e) => ({ nr: e.nr, typ: e.typ, id: e.id, status: e.status, meldung: e.meldung }));
}

/** Objekte, die ein Undo noch zurückbauen würde. */
export function offeneObjekte(objekte: ObjektAnsicht[]): ObjektAnsicht[] {
  return objekte.filter((o) => o.status === undefined || o.status === 'offen' || o.status === 'fehlgeschlagen');
}

/** Eine ID, ein Login oder ein Link, den das Szenario mit reportResult gemeldet hat. */
export interface ErgebnisAnsicht {
  art: 'id' | 'login' | 'link';
  name: string;
  wert: string;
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
  status: 'wartend',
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
    case 'undo-ergebnis': {
      const nr = Number(d['nr']);
      const objekt: ObjektAnsicht = {
        nr,
        typ: String(d['objektTyp']),
        id: String(d['id']),
        status: d['status'] as UndoStatus,
        meldung: (d['meldung'] as string | undefined) ?? null,
      };
      const objekte = verlauf.objekte.filter((o) => o.nr !== nr);
      return { ...verlauf, objekte: [...objekte, objekt] };
    }
    case 'ergebnis':
      return {
        ...verlauf,
        ergebnisse: [
          ...verlauf.ergebnisse,
          { art: d['art'] as ErgebnisAnsicht['art'], name: String(d['name']), wert: String(d['wert']) },
        ],
      };
    default:
      return verlauf;
  }
}

export const UNDO_STATUS_TEXT: Record<UndoStatus, string> = {
  offen: 'offen',
  zurueckgebaut: 'zurückgebaut',
  uebersprungen: 'übersprungen mit Warnung',
  fehlgeschlagen: 'fehlgeschlagen',
  verworfen: 'verworfen',
};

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
  abbruch: 'Abbruch (vom Nutzer beendet)',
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
  return `/api/laeufe/${encodeURIComponent(laufId)}/report`;
}

/** mailto-Link mit vorbefülltem Betreff und Text, der Empfänger bleibt ohne Support-Adresse leer. */
export function mailtoLink(empfaenger: string | null, daten: MailDaten): string {
  const betreff = `Fehlerreport: ${daten.szenarioId} (Lauf ${daten.laufId})`;
  const meldung = (daten.fehlermeldung ?? '').slice(0, MAX_MELDUNG_IN_MAIL);
  const text = [
    'Guten Tag,',
    '',
    daten.fehlerklasse === 'abbruch' ? 'ein Lauf wurde abgebrochen.' : 'ein Lauf ist fehlgeschlagen.',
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
