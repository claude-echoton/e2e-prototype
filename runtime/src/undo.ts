import { isAbsolute, relative, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import type { Page, BrowserContext } from '@playwright/test';

export type UndoStatus = 'reverted' | 'skipped' | 'failed';

/** An entry of the run log as the backend hands it to the undo run (ADR 0002). */
export interface UndoRunLogEntry {
  nr: number;
  objectType: string;
  id: string;
  handler: string;
  params: Record<string, unknown>;
}

/** Everything a handler knows about the object: only the run log, never state from the scenario (ADR 0002). */
export interface UndoContext {
  objectType: string;
  id: string;
  params: Record<string, unknown>;
  /** Runs `action` in a dedicated browser context of the persona that the entry names in `params.persona` or that the call chooses. */
  as<T>(personaName: string, action: (page: Page, context: BrowserContext) => Promise<T>): Promise<T>;
}

/** Result of `check`: `true` or `{ ok: true }` if the expected state holds, otherwise with an optional hint. */
export type CheckResult = boolean | { ok: boolean; hint?: string };

/** An undo handler in the test package: a module with the named exports `check` and `undo`. */
export interface UndoHandler {
  check(context: UndoContext): CheckResult | Promise<CheckResult>;
  undo(context: UndoContext): void | Promise<void>;
}

export interface UndoDependencies {
  /** Loads the package's handler module, `handler` is the path relative to the package. */
  loadHandler(handler: string): Promise<unknown>;
  context(entry: UndoRunLogEntry): UndoContext;
  /** Reports the result to the backend. Throws if the backend does not accept it. */
  report(entry: UndoRunLogEntry, status: UndoStatus, message?: string): Promise<void>;
  /** Wraps a compensating action as a step in the live progress. */
  step<T>(name: string, body: () => Promise<T>): Promise<T>;
}

export interface UndoSummary {
  reverted: number;
  skipped: number;
  failed: { nr: number; objectType: string; id: string; message: string }[];
}

function validateHandler(module: unknown, path: string): UndoHandler {
  const m = module as Partial<UndoHandler> | null;
  if (typeof m?.check !== 'function' || typeof m?.undo !== 'function') {
    throw new Error(`Handler '${path}' exportiert nicht beide Funktionen 'check' und 'undo'`);
  }
  return m as UndoHandler;
}

function normalize(result: CheckResult): { ok: boolean; hint?: string } {
  return typeof result === 'boolean' ? { ok: result } : result;
}

function errorText(error: unknown): string {
  return (error instanceof Error ? error.message : String(error)).split('\n')[0].slice(0, 500);
}

/**
 * Reverts the objects of the run log in the given order. `check` runs before each compensating action: if the
 * state deviates, the object is skipped and the hint is reported. A failed compensating action does not stop the
 * others, its result goes into the run log and the entry stays open.
 */
export async function runUndo(entries: UndoRunLogEntry[], deps: UndoDependencies): Promise<UndoSummary> {
  const summary: UndoSummary = { reverted: 0, skipped: 0, failed: [] };
  for (const entry of entries) {
    let status: UndoStatus;
    let message: string | undefined;
    try {
      const handler = validateHandler(await deps.loadHandler(entry.handler), entry.handler);
      const context = deps.context(entry);
      const outcome = await deps.step(`Undo ${entry.objectType} ${entry.id}`, async () => {
        const check = normalize(await handler.check(context));
        if (!check.ok) return { skipped: check.hint ?? 'Zustand weicht vom erwarteten ab' };
        await handler.undo(context);
        return {};
      });
      if ('skipped' in outcome) {
        status = 'skipped';
        message = outcome.skipped;
      } else {
        status = 'reverted';
      }
    } catch (error) {
      status = 'failed';
      message = errorText(error);
    }
    if (status === 'reverted') summary.reverted++;
    else if (status === 'skipped') summary.skipped++;
    else summary.failed.push({ nr: entry.nr, objectType: entry.objectType, id: entry.id, message: message ?? '' });
    await deps.report(entry, status, message);
  }
  return summary;
}

/** Resolves the handler path inside the package and loads the module. Paths from the run log must not leave the package. */
export function loadHandlerFromPackage(packagePath: string): (handler: string) => Promise<unknown> {
  const root = resolve(packagePath);
  return async (handler) => {
    const target = resolve(root, handler);
    const rel = relative(root, target);
    if (rel === '' || rel.startsWith('..') || isAbsolute(rel)) {
      throw new Error(`Handler '${handler}' liegt außerhalb des Pakets`);
    }
    try {
      return await import(pathToFileURL(target).href);
    } catch (error) {
      throw new Error(`Handler '${handler}' nicht ladbar: ${errorText(error)}`);
    }
  };
}

/** The personas the handlers need: `params.persona` of each entry, without duplicates. */
export function requiredPersonas(entries: UndoRunLogEntry[]): string[] {
  const names = entries.map((e) => e.params.persona).filter((p): p is string => typeof p === 'string' && p !== '');
  return [...new Set(names)];
}
