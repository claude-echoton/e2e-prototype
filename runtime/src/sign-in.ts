import type { Browser, BrowserContext, Page } from '@playwright/test';
import { join } from 'node:path';
import { ensureSession, type PersonaLoginOptions } from './persona.js';
import { persona, runConfig } from './environment.js';

function loginOptions(personaName: string): PersonaLoginOptions {
  const config = runConfig();
  const p = persona(config, personaName);
  return {
    loginUrl: config.appUrl,
    username: p.username,
    password: p.password,
    sessionPath: join(config.sessionsPath, `${p.name}.json`),
  };
}

/**
 * Returns the path of the configured persona's `storageState`. A valid stored session is reused,
 * otherwise the runtime signs the persona in again through the OIDC login form.
 */
export async function signIn(browser: Browser, personaName: string): Promise<string> {
  return (await ensureSession(browser, loginOptions(personaName))).sessionPath;
}

export interface Personas {
  /** Runs `action` in a dedicated browser context of the persona and closes it afterwards. */
  as<T>(personaName: string, action: (page: Page, context: BrowserContext) => Promise<T>): Promise<T>;
}

/**
 * Declares the personas the scenario needs. Unknown personas fail immediately as an environment error,
 * before any data is created.
 */
export async function personas(browser: Browser, names: readonly string[]): Promise<Personas> {
  const options = new Map(names.map((n) => [n, loginOptions(n)]));
  const sessions = new Map<string, string>();
  for (const [name, o] of options) {
    sessions.set(name, (await ensureSession(browser, o)).sessionPath);
  }
  return {
    async as(personaName, action) {
      const sessionPath = sessions.get(personaName);
      if (!sessionPath) {
        throw new Error(`Persona '${personaName}' wurde im Szenario nicht deklariert`);
      }
      const context = await browser.newContext({ storageState: sessionPath });
      try {
        return await action(await context.newPage(), context);
      } finally {
        await context.close();
      }
    },
  };
}
