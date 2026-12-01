import type { Fehlerklasse } from './ereignis.js';

/** Umgebung nicht wie erwartet: App oder IdP nicht erreichbar, Login fehlgeschlagen, Voraussetzung fehlt. */
export class UmgebungsFehler extends Error {
  override name = 'UmgebungsFehler';
}

export interface FehlerInfo {
  message?: string;
  stack?: string;
}

// eslint-disable-next-line no-control-regex
const ANSI = /\u001b\[[0-9;]*m/g;

export function ohneFarben(text: string): string {
  return text.replace(ANSI, '');
}

const ASSERTION = /(^|\n)\s*(Error: )?(Timed out \d+ms waiting for )?expect(\.soft|\.poll)?\(/;
const TEST_ZEITLIMIT = /Test timeout of \d+ms exceeded/;
const NETZ = /net::ERR_|ECONNREFUSED|ECONNRESET|ENOTFOUND|EAI_AGAIN|ETIMEDOUT/;
const NAVIGATION_ZEITLIMIT = /(page|frame)\.(goto|reload|waitForURL|waitForLoadState|goBack|goForward): Timeout/;

/**
 * Ordnet einen Fehler der Fehlerklasse zu (GLOSSARY "Fehlerklasse"):
 * Assertion (App-Verhalten weicht ab), Umgebung (nicht erreichbar, Login, Zeitlimit) sonst Tool/Test (Selektor, Exception).
 */
export function klassifiziereFehler(fehler: FehlerInfo): Fehlerklasse {
  const text = ohneFarben(`${fehler.message ?? ''}\n${fehler.stack ?? ''}`);
  const kopf = ohneFarben(fehler.message ?? '');
  if (/UmgebungsFehler/.test(text)) return 'umgebung';
  if (TEST_ZEITLIMIT.test(kopf)) return 'umgebung';
  if (ASSERTION.test(kopf)) return 'assertion';
  if (NETZ.test(kopf) || NAVIGATION_ZEITLIMIT.test(kopf)) return 'umgebung';
  return 'tool';
}
