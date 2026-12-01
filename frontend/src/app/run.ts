export type RunStatus = 'waiting' | 'running' | 'passed' | 'failed';
export type ErrorClass = 'assertion' | 'environment' | 'tool' | 'abort';

export type RunMode = 'run' | 'undo';
export type UndoStatus = 'open' | 'reverted' | 'skipped' | 'failed' | 'discarded';

export interface Run {
  id: string;
  scenarioId: string;
  scenarioVersion: string | null;
  packageVersion: string;
  name: string | null;
  dataMode: boolean;
  status: RunStatus;
  errorClass: ErrorClass | null;
  errorMessage: string | null;
  createdAt: string;
  startedAt: string | null;
  finishedAt: string | null;
  mode: RunMode;
  /** For an undo run: the run being reverted. */
  undoOf: string | null;
}

/** A run with undo entries that are still open (never reverted, or the revert failed). */
export interface OpenUndo {
  run: Run;
  open: number;
}

export interface RunQueue {
  current: Run | null;
  waiting: Run[];
}

export interface RunEvent {
  type: string;
  data: Record<string, unknown>;
}

export interface StepView {
  name: string;
  status: 'running' | 'ok' | 'error';
  durationMs?: number;
}

/** An object created by the run, taken from the run log. */
export interface ObjectView {
  nr: number;
  objectType: string;
  id: string;
  /** Absent while the run log is not loaded yet: the entry then counts as open. */
  status?: UndoStatus;
  message?: string | null;
}

export interface RunLogEntry {
  nr: number;
  objectType: string;
  id: string;
  status: UndoStatus;
  message: string | null;
}

export function fromRunLog(entries: RunLogEntry[]): ObjectView[] {
  return entries.map((e) => ({ nr: e.nr, objectType: e.objectType, id: e.id, status: e.status, message: e.message }));
}

/** Objects that an undo would still revert. */
export function openObjects(objects: ObjectView[]): ObjectView[] {
  return objects.filter((o) => o.status === undefined || o.status === 'open' || o.status === 'failed');
}

/** An ID, a login or a link that the scenario reported via reportResult. */
export interface ResultView {
  kind: 'id' | 'login' | 'link';
  name: string;
  value: string;
}

export interface RunProgress {
  status: RunStatus;
  errorClass: ErrorClass | null;
  errorMessage: string | null;
  steps: StepView[];
  log: string[];
  objects: ObjectView[];
  results: ResultView[];
}

export const INITIAL_PROGRESS: RunProgress = {
  status: 'waiting',
  errorClass: null,
  errorMessage: null,
  steps: [],
  log: [],
  objects: [],
  results: [],
};

export function isWebLink(value: string): boolean {
  return /^https?:\/\//i.test(value);
}

export function isFinished(status: RunStatus): boolean {
  return status === 'passed' || status === 'failed';
}

/** Unknown event types are ignored. */
export function applyEvent(progress: RunProgress, event: RunEvent): RunProgress {
  const d = event.data;
  switch (event.type) {
    case 'status':
      return {
        ...progress,
        status: d['status'] as RunStatus,
        errorClass: (d['errorClass'] as ErrorClass | undefined) ?? null,
        errorMessage: (d['errorMessage'] as string | undefined) ?? null,
      };
    case 'step': {
      const name = String(d['name']);
      const status = d['status'] === 'started' ? 'running' : (d['status'] as StepView['status']);
      const entry: StepView = { name, status, durationMs: d['durationMs'] as number | undefined };
      const index = progress.steps.findIndex((s) => s.name === name && s.status === 'running');
      const steps = [...progress.steps];
      if (index >= 0) {
        steps[index] = entry;
      } else {
        steps.push(entry);
      }
      return { ...progress, steps };
    }
    case 'log':
      return { ...progress, log: [...progress.log, String(d['text'])] };
    case 'undo': {
      const nr = Number(d['nr']);
      if (progress.objects.some((o) => o.nr === nr)) {
        return progress;
      }
      return { ...progress, objects: [...progress.objects, { nr, objectType: String(d['objectType']), id: String(d['id']) }] };
    }
    case 'undo-result': {
      const nr = Number(d['nr']);
      const item: ObjectView = {
        nr,
        objectType: String(d['objectType']),
        id: String(d['id']),
        status: d['status'] as UndoStatus,
        message: (d['message'] as string | undefined) ?? null,
      };
      const objects = progress.objects.filter((o) => o.nr !== nr);
      return { ...progress, objects: [...objects, item] };
    }
    case 'result':
      return {
        ...progress,
        results: [
          ...progress.results,
          { kind: d['kind'] as ResultView['kind'], name: String(d['name']), value: String(d['value']) },
        ],
      };
    default:
      return progress;
  }
}

export const UNDO_STATUS_TEXT: Record<UndoStatus, string> = {
  open: 'offen',
  reverted: 'zurückgebaut',
  skipped: 'übersprungen mit Warnung',
  failed: 'fehlgeschlagen',
  discarded: 'verworfen',
};

export const STATUS_TEXT: Record<RunStatus, string> = {
  waiting: 'wartet',
  running: 'läuft',
  passed: 'bestanden',
  failed: 'fehlgeschlagen',
};

export const ERROR_CLASS_TEXT: Record<ErrorClass, string> = {
  assertion: 'Fachlicher Fehler (Erwartung nicht erfüllt)',
  environment: 'Umgebungsfehler (z. B. Zeitlimit, App nicht erreichbar)',
  tool: 'Fehler im Test-Tool',
  abort: 'Abbruch (vom Nutzer beendet)',
};

export const REPORT_NOTICE =
  'Der Report enthält Logs, Screenshots und einen Trace aus der Testumgebung, also auch fachliche Daten. ' +
  'Bekannte Passwörter und der Zugang zum Tool sind maskiert. Restrisiko: Der Trace kann Session-Cookies und Tokens ' +
  'enthalten. Das Tool versendet nichts selbst: Laden Sie das ZIP herunter und hängen Sie es an die E-Mail an.';

export interface MailData {
  scenarioId: string;
  runId: string;
  packageVersion: string;
  errorClass: ErrorClass | null;
  errorMessage: string | null;
}

const MAX_MESSAGE_IN_MAIL = 500;

export function reportUrl(runId: string): string {
  return `/api/runs/${encodeURIComponent(runId)}/report`;
}

/** mailto link with prefilled subject and body; the recipient is left empty if no support address is configured. */
export function mailtoLink(recipient: string | null, data: MailData): string {
  const subject = `Fehlerreport: ${data.scenarioId} (Lauf ${data.runId})`;
  const message = (data.errorMessage ?? '').slice(0, MAX_MESSAGE_IN_MAIL);
  const text = [
    'Guten Tag,',
    '',
    data.errorClass === 'abort' ? 'ein Lauf wurde abgebrochen.' : 'ein Lauf ist fehlgeschlagen.',
    '',
    `Szenario: ${data.scenarioId}`,
    `Lauf: ${data.runId}`,
    `Paketversion: ${data.packageVersion}`,
    `Fehlerklasse: ${data.errorClass ? ERROR_CLASS_TEXT[data.errorClass] : 'unbekannt'}`,
    `Fehlermeldung: ${message}`,
    '',
    'Bitte das heruntergeladene ZIP anhängen.',
  ].join('\n');
  return `mailto:${recipient ? encodeURIComponent(recipient).replace(/%40/g, '@') : ''}` +
    `?subject=${encodeURIComponent(subject)}&body=${encodeURIComponent(text)}`;
}
