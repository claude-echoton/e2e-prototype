/** Version des Ereignis-Formats zwischen Runtime und Backend (ADR 0001). */
export const EVENT_VERSION = 1;

export type ErrorClass = 'assertion' | 'environment' | 'tool';

export type RunEvent =
  | { basis: 1; type: 'start' }
  | { basis: 1; type: 'step'; name: string; status: 'started' | 'ok' | 'error'; durationMs?: number }
  | { basis: 1; type: 'log'; source: 'stdout' | 'stderr'; text: string }
  | {
      basis: 1;
      type: 'undo-result';
      nr: number;
      objectType: string;
      id: string;
      status: 'reverted' | 'skipped' | 'failed';
      message?: string;
    }
  | { basis: 1; type: 'result'; kind: 'id' | 'login' | 'link'; name: string; value: string }
  | { basis: 1; type: 'end'; status: 'passed' }
  | { basis: 1; type: 'end'; status: 'failed'; error: { errorClass: ErrorClass; message: string } };

/** Eine JSON-Zeile des Reporters auf stdout. */
export function ereignisZeile(ereignis: RunEvent): string {
  return JSON.stringify(ereignis) + '\n';
}
