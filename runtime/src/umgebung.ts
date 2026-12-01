import { EnvironmentError } from './fehlerklasse.js';

export interface PersonaConfig {
  name: string;
  role: string;
  username: string;
  password: string;
}

/** Konfiguration des Laufs, die das Backend dem Kindprozess als Umgebungsvariablen mitgibt. */
export interface RunConfig {
  runId: string;
  appUrl: string;
  idpUrl: string;
  personas: PersonaConfig[];
  /** Im Manifest unter `prerequisites.personas` deklarierte Namen, `undefined` ohne Angabe (Undo-Lauf, kein Szenario). */
  declaredPersonas?: string[];
  sessionsPath: string;
  runPath: string;
}

function pflicht(env: NodeJS.ProcessEnv, name: string): string {
  const wert = env[name];
  if (!wert) throw new Error(`Umgebungsvariable ${name} fehlt: Das Szenario läuft nicht unter der Basis`);
  return wert;
}

export function runConfig(env: NodeJS.ProcessEnv = process.env): RunConfig {
  return {
    runId: pflicht(env, 'BASIS_RUN_ID'),
    appUrl: pflicht(env, 'BASIS_APP_URL'),
    idpUrl: pflicht(env, 'BASIS_IDP_URL'),
    personas: JSON.parse(env.BASIS_PERSONAS ?? '[]') as PersonaConfig[],
    declaredPersonas: env.BASIS_PERSONAS_DECLARED ? (JSON.parse(env.BASIS_PERSONAS_DECLARED) as string[]) : undefined,
    sessionsPath: pflicht(env, 'BASIS_SESSIONS_PATH'),
    runPath: pflicht(env, 'BASIS_RUN_PATH'),
  };
}

export function persona(konfig: RunConfig, name: string): PersonaConfig {
  if (konfig.declaredPersonas && !konfig.declaredPersonas.includes(name)) {
    throw new EnvironmentError(`Voraussetzung nicht erfüllt: Persona ${name} nicht im Manifest deklariert`);
  }
  const gefunden = konfig.personas.find((p) => p.name === name);
  if (!gefunden) {
    throw new EnvironmentError(`Voraussetzung nicht erfüllt: Persona '${name}' ist nicht konfiguriert`);
  }
  return gefunden;
}
