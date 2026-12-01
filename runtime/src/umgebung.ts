import { UmgebungsFehler } from './fehlerklasse.js';

export interface PersonaKonfig {
  name: string;
  rolle: string;
  benutzername: string;
  passwort: string;
}

/** Konfiguration des Laufs, die das Backend dem Kindprozess als Umgebungsvariablen mitgibt. */
export interface LaufKonfiguration {
  laufId: string;
  appUrl: string;
  idpUrl: string;
  personas: PersonaKonfig[];
  /** Im Manifest unter `voraussetzungen.personas` deklarierte Namen, `undefined` ohne Angabe (Undo-Lauf, kein Szenario). */
  deklariertePersonas?: string[];
  sessionsPfad: string;
  laufPfad: string;
}

function pflicht(env: NodeJS.ProcessEnv, name: string): string {
  const wert = env[name];
  if (!wert) throw new Error(`Umgebungsvariable ${name} fehlt: Das Szenario läuft nicht unter der Basis`);
  return wert;
}

export function laufKonfiguration(env: NodeJS.ProcessEnv = process.env): LaufKonfiguration {
  return {
    laufId: pflicht(env, 'BASIS_LAUF_ID'),
    appUrl: pflicht(env, 'BASIS_APP_URL'),
    idpUrl: pflicht(env, 'BASIS_IDP_URL'),
    personas: JSON.parse(env.BASIS_PERSONAS ?? '[]') as PersonaKonfig[],
    deklariertePersonas: env.BASIS_PERSONAS_DEKLARIERT ? (JSON.parse(env.BASIS_PERSONAS_DEKLARIERT) as string[]) : undefined,
    sessionsPfad: pflicht(env, 'BASIS_SESSIONS_PFAD'),
    laufPfad: pflicht(env, 'BASIS_LAUF_PFAD'),
  };
}

export function persona(konfig: LaufKonfiguration, name: string): PersonaKonfig {
  if (konfig.deklariertePersonas && !konfig.deklariertePersonas.includes(name)) {
    throw new UmgebungsFehler(`Voraussetzung nicht erfüllt: Persona ${name} nicht im Manifest deklariert`);
  }
  const gefunden = konfig.personas.find((p) => p.name === name);
  if (!gefunden) {
    throw new UmgebungsFehler(`Voraussetzung nicht erfüllt: Persona '${name}' ist nicht konfiguriert`);
  }
  return gefunden;
}
