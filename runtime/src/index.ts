export { RUNTIME_VERSION } from './version.js';
export { ensureSession, loginPersona } from './persona.js';
export type { PersonaLoginOptions, Session } from './persona.js';
export { personas, signIn } from './sign-in.js';
export type { Personas } from './sign-in.js';
export { step } from './step.js';
export { runConfig } from './environment.js';
export type { PersonaConfig, RunConfig } from './environment.js';
export { registerUndo, reportToBackend } from './loopback.js';
export type { UndoEntry } from './loopback.js';
export type { CheckResult, UndoContext, UndoHandler, UndoRunLogEntry, UndoStatus } from './undo.js';
export { dataReady, reportResult } from './data.js';
export type { ReportedResult, ResultKind } from './data.js';
export { classifyError, EnvironmentError } from './error-class.js';
export { EVENT_VERSION } from './event.js';
export type { ErrorClass, RunEvent } from './event.js';
// Scenarios import test and expect from here so that runner and scenario share the same Playwright instance.
export { test, expect } from '@playwright/test';
