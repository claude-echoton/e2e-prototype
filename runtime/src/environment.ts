import { EnvironmentError } from './error-class.js';

export interface PersonaConfig {
  name: string;
  role: string;
  username: string;
  password: string;
}

/** Configuration of the run that the backend passes to the child process as environment variables. */
export interface RunConfig {
  runId: string;
  appUrl: string;
  idpUrl: string;
  personas: PersonaConfig[];
  /** Names declared in the manifest under `prerequisites.personas`, `undefined` if absent (undo run, no scenario). */
  declaredPersonas?: string[];
  sessionsPath: string;
  runPath: string;
}

function required(env: NodeJS.ProcessEnv, name: string): string {
  const value = env[name];
  if (!value) throw new Error(`Umgebungsvariable ${name} fehlt: Das Szenario läuft nicht unter der Basis`);
  return value;
}

export function runConfig(env: NodeJS.ProcessEnv = process.env): RunConfig {
  return {
    runId: required(env, 'BASIS_RUN_ID'),
    appUrl: required(env, 'BASIS_APP_URL'),
    idpUrl: required(env, 'BASIS_IDP_URL'),
    personas: JSON.parse(env.BASIS_PERSONAS ?? '[]') as PersonaConfig[],
    declaredPersonas: env.BASIS_PERSONAS_DECLARED ? (JSON.parse(env.BASIS_PERSONAS_DECLARED) as string[]) : undefined,
    sessionsPath: required(env, 'BASIS_SESSIONS_PATH'),
    runPath: required(env, 'BASIS_RUN_PATH'),
  };
}

export function persona(config: RunConfig, name: string): PersonaConfig {
  if (config.declaredPersonas && !config.declaredPersonas.includes(name)) {
    throw new EnvironmentError(`Voraussetzung nicht erfüllt: Persona ${name} nicht im Manifest deklariert`);
  }
  const found = config.personas.find((p) => p.name === name);
  if (!found) {
    throw new EnvironmentError(`Voraussetzung nicht erfüllt: Persona '${name}' ist nicht konfiguriert`);
  }
  return found;
}
