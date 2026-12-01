export { RUNTIME_VERSION } from './version.js';
export { ensureSession, loginPersona } from './persona.js';
export type { PersonaLoginOptions, Session } from './persona.js';
export { personas, signIn } from './anmelden.js';
export type { Personas } from './anmelden.js';
export { step } from './schritt.js';
export { runConfig } from './umgebung.js';
export type { PersonaConfig, RunConfig } from './umgebung.js';
export { registerUndo, reportToBackend } from './loopback.js';
export type { UndoEntry } from './loopback.js';
export type { CheckResult, UndoContext, UndoHandler, UndoRunLogEntry, UndoStatus } from './undo.js';
export { dataReady, reportResult } from './daten.js';
export type { ReportedResult, ResultKind } from './daten.js';
export { classifyError, EnvironmentError } from './fehlerklasse.js';
export { EVENT_VERSION } from './ereignis.js';
export type { ErrorClass, RunEvent } from './ereignis.js';
// Szenarien importieren test und expect von hier, damit Runner und Szenario dieselbe Playwright-Instanz nutzen.
export { test, expect } from '@playwright/test';
