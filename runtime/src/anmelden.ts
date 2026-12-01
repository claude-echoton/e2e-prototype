import type { Browser, BrowserContext, Page } from '@playwright/test';
import { join } from 'node:path';
import { ensureSession, type PersonaLoginOptions } from './persona.js';
import { persona, runConfig } from './umgebung.js';

function loginOptionen(personaName: string): PersonaLoginOptions {
  const konfig = runConfig();
  const p = persona(konfig, personaName);
  return {
    loginUrl: konfig.appUrl,
    username: p.username,
    password: p.password,
    sessionPath: join(konfig.sessionsPath, `${p.name}.json`),
  };
}

/**
 * Liefert den Pfad des `storageState` der konfigurierten Persona. Eine gültige gespeicherte Session wird
 * weiterverwendet, sonst meldet die Runtime die Persona über die OIDC-Login-Maske neu an.
 */
export async function signIn(browser: Browser, personaName: string): Promise<string> {
  return (await ensureSession(browser, loginOptionen(personaName))).sessionPath;
}

export interface Personas {
  /**
   * Führt `action` in einem eigenen Browser-Kontext der Persona aus und schließt ihn danach.
   */
  as<T>(personaName: string, action: (page: Page, context: BrowserContext) => Promise<T>): Promise<T>;
}

/**
 * Deklariert die Personas, die das Szenario braucht. Unbekannte Personas scheitern sofort als Umgebungsfehler,
 * bevor Daten angelegt werden.
 */
export async function personas(browser: Browser, namen: readonly string[]): Promise<Personas> {
  const optionen = new Map(namen.map((n) => [n, loginOptionen(n)]));
  const sitzungen = new Map<string, string>();
  for (const [name, o] of optionen) {
    sitzungen.set(name, (await ensureSession(browser, o)).sessionPath);
  }
  return {
    async as(personaName, action) {
      const sessionPath = sitzungen.get(personaName);
      if (!sessionPath) {
        throw new Error(`Persona '${personaName}' wurde im Szenario nicht deklariert`);
      }
      const kontext = await browser.newContext({ storageState: sessionPath });
      try {
        return await action(await kontext.newPage(), kontext);
      } finally {
        await kontext.close();
      }
    },
  };
}
