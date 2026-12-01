import type { Ereignis } from './ereignis.js';

/**
 * Meldet ein Ereignis über den Loopback-Endpunkt an das Backend (Token je Lauf, ADR 0001).
 * Kehrt erst nach der Antwort des Backends zurück. Das Ende eines Laufs meldet nur der Reporter.
 */
export async function meldeAnBackend(ereignis: Exclude<Ereignis, { typ: 'ende' }>, env: NodeJS.ProcessEnv = process.env): Promise<void> {
  const url = env.BASIS_LOOPBACK_URL;
  const laufId = env.BASIS_LAUF_ID;
  const token = env.BASIS_LAUF_TOKEN;
  if (!url || !laufId || !token) {
    throw new Error('Loopback nicht verfügbar: BASIS_LOOPBACK_URL, BASIS_LAUF_ID oder BASIS_LAUF_TOKEN fehlt');
  }
  const antwort = await fetch(`${url}/intern/laeufe/${encodeURIComponent(laufId)}/ereignisse`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
    body: JSON.stringify(ereignis),
  });
  if (antwort.status !== 204) {
    throw new Error(`Backend hat das Ereignis abgelehnt (HTTP ${antwort.status})`);
  }
}
