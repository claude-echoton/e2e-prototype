import type { Ereignis } from './ereignis.js';

/** POST an den Loopback-Endpunkt des laufenden Laufs (Token je Lauf, ADR 0001). Kehrt erst nach der Antwort zurück. */
export async function sendeAnLoopback(ziel: 'ereignisse' | 'undo', body: unknown, env: NodeJS.ProcessEnv): Promise<void> {
  const url = env.BASIS_LOOPBACK_URL;
  const laufId = env.BASIS_LAUF_ID;
  const token = env.BASIS_LAUF_TOKEN;
  if (!url || !laufId || !token) {
    throw new Error('Loopback nicht verfügbar: BASIS_LOOPBACK_URL, BASIS_LAUF_ID oder BASIS_LAUF_TOKEN fehlt');
  }
  const antwort = await fetch(`${url}/intern/laeufe/${encodeURIComponent(laufId)}/${ziel}`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
    body: JSON.stringify(body),
  });
  if (antwort.status !== 204) {
    throw new Error(`Backend hat den Aufruf abgelehnt (HTTP ${antwort.status})`);
  }
}

/**
 * Meldet ein Ereignis über den Loopback-Endpunkt an das Backend.
 * Das Ende eines Laufs meldet nur der Reporter.
 */
export function meldeAnBackend(ereignis: Exclude<Ereignis, { typ: 'ende' }>, env: NodeJS.ProcessEnv = process.env): Promise<void> {
  return sendeAnLoopback('ereignisse', ereignis, env);
}

/** Ein Undo-Eintrag: das angelegte Objekt, der Name des Undo-Handlers im Testpaket und dessen Parameter (ADR 0002). */
export interface UndoEintrag {
  typ: string;
  id: string;
  handler: string;
  params?: Record<string, unknown>;
}

/**
 * Registriert den Undo-Eintrag für ein soeben angelegtes Objekt. Der Aufruf kehrt erst zurück, nachdem das Backend
 * den Eintrag in SQLite geschrieben hat, und wirft, wenn das Schreiben scheitert: Ohne Eintrag darf der nächste
 * Schritt nicht weiterlaufen.
 */
export function registerUndo(eintrag: UndoEintrag, env: NodeJS.ProcessEnv = process.env): Promise<void> {
  for (const feld of ['typ', 'id', 'handler'] as const) {
    if (typeof eintrag[feld] !== 'string' || eintrag[feld].trim() === '') {
      return Promise.reject(new Error(`registerUndo: '${feld}' muss ein nicht leerer Text sein`));
    }
  }
  const params = eintrag.params ?? {};
  if (typeof params !== 'object' || params === null || Array.isArray(params)) {
    return Promise.reject(new Error("registerUndo: 'params' muss ein Objekt sein"));
  }
  return sendeAnLoopback('undo', { basis: 1, typ: eintrag.typ, id: eintrag.id, handler: eintrag.handler, params }, env);
}
