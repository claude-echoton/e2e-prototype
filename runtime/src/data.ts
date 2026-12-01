import { test } from '@playwright/test';
import { DATA_READY_MARKER, isDataMode } from './data-mode.js';
import { postToLoopback } from './loopback.js';

export type ResultKind = 'id' | 'login' | 'link';

/** A result of the scenario that the UI shows after the run: an ID, a login or a link. */
export interface ReportedResult {
  kind: ResultKind;
  name: string;
  value: string;
}

const MAX_TEXT = 500;
const KINDS: readonly ResultKind[] = ['id', 'login', 'link'];

/** Marks the end of data creation. In data mode the run ends successfully here; otherwise the scenario continues. */
export function dataReady(env: NodeJS.ProcessEnv = process.env): void {
  if (isDataMode(env)) {
    test.skip(true, DATA_READY_MARKER);
  }
}

/** Reports an ID, a login or a link for the UI. Returns after the backend responds and throws on rejection. */
export function reportResult(result: ReportedResult, env: NodeJS.ProcessEnv = process.env): Promise<void> {
  if (!KINDS.includes(result.kind)) {
    return Promise.reject(new Error(`reportResult: 'kind' muss id, login oder link sein`));
  }
  for (const field of ['name', 'value'] as const) {
    if (typeof result[field] !== 'string' || result[field].trim() === '') {
      return Promise.reject(new Error(`reportResult: '${field}' muss ein nicht leerer Text sein`));
    }
  }
  if (result.name.length > MAX_TEXT || result.value.length > MAX_TEXT) {
    return Promise.reject(new Error(`reportResult: 'name' und 'value' dürfen höchstens ${MAX_TEXT} Zeichen lang sein`));
  }
  if (result.kind === 'link' && !/^https?:\/\//i.test(result.value)) {
    return Promise.reject(new Error(`reportResult: ein Link muss mit http:// oder https:// beginnen`));
  }
  return postToLoopback(
    'events',
    { basis: 1, type: 'result', kind: result.kind, name: result.name, value: result.value },
    env,
  );
}
