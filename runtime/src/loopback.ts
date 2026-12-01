import type { RunEvent } from './event.js';

/** POST to the loopback endpoint of the running run (one token per run, ADR 0001). Returns only after the response. */
export async function postToLoopback(target: 'events' | 'undo', body: unknown, env: NodeJS.ProcessEnv): Promise<void> {
  const url = env.BASIS_LOOPBACK_URL;
  const runId = env.BASIS_RUN_ID;
  const token = env.BASIS_RUN_TOKEN;
  if (!url || !runId || !token) {
    throw new Error('Loopback nicht verfügbar: BASIS_LOOPBACK_URL, BASIS_RUN_ID oder BASIS_RUN_TOKEN fehlt');
  }
  const response = await fetch(`${url}/internal/runs/${encodeURIComponent(runId)}/${target}`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
    body: JSON.stringify(body),
  });
  if (response.status !== 204) {
    throw new Error(`Backend hat den Aufruf abgelehnt (HTTP ${response.status})`);
  }
}

/**
 * Reports an event to the backend through the loopback endpoint.
 * Only the reporter reports the end of a run.
 */
export function reportToBackend(event: Exclude<RunEvent, { type: 'end' }>, env: NodeJS.ProcessEnv = process.env): Promise<void> {
  return postToLoopback('events', event, env);
}

/** An undo entry: the created object, the name of the undo handler in the test package and its parameters (ADR 0002). */
export interface UndoEntry {
  objectType: string;
  id: string;
  handler: string;
  params?: Record<string, unknown>;
}

/**
 * Registers the undo entry for an object that was just created. The call returns only after the backend has
 * written the entry to SQLite and throws if writing fails: without an entry the next step must not continue.
 */
export function registerUndo(entry: UndoEntry, env: NodeJS.ProcessEnv = process.env): Promise<void> {
  for (const field of ['objectType', 'id', 'handler'] as const) {
    if (typeof entry[field] !== 'string' || entry[field].trim() === '') {
      return Promise.reject(new Error(`registerUndo: '${field}' muss ein nicht leerer Text sein`));
    }
  }
  const params = entry.params ?? {};
  if (typeof params !== 'object' || params === null || Array.isArray(params)) {
    return Promise.reject(new Error("registerUndo: 'params' muss ein Objekt sein"));
  }
  return postToLoopback('undo', { basis: 1, objectType: entry.objectType, id: entry.id, handler: entry.handler, params }, env);
}
