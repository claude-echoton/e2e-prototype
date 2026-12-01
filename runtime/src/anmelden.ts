import type { Browser, BrowserContext, Page } from '@playwright/test';
import { join } from 'node:path';
import { stelleSitzungSicher, type PersonaLoginOptionen } from './persona.js';
import { laufKonfiguration, persona } from './umgebung.js';

function loginOptionen(personaName: string): PersonaLoginOptionen {
  const konfig = laufKonfiguration();
  const p = persona(konfig, personaName);
  return {
    loginUrl: konfig.appUrl,
    benutzername: p.benutzername,
    passwort: p.passwort,
    sessionPfad: join(konfig.sessionsPfad, `${p.name}.json`),
  };
}

/**
 * Liefert den Pfad des `storageState` der konfigurierten Persona. Eine gültige gespeicherte Session wird
 * weiterverwendet, sonst meldet die Runtime die Persona über die OIDC-Login-Maske neu an.
 */
export async function anmelden(browser: Browser, personaName: string): Promise<string> {
  return (await stelleSitzungSicher(browser, loginOptionen(personaName))).sessionPfad;
}

export interface Personas {
  /**
   * Führt `aktion` in einem eigenen Browser-Kontext der Persona aus und schließt ihn danach.
   */
  als<T>(personaName: string, aktion: (seite: Page, kontext: BrowserContext) => Promise<T>): Promise<T>;
}

/**
 * Deklariert die Personas, die das Szenario braucht. Unbekannte Personas scheitern sofort als Umgebungsfehler,
 * bevor Daten angelegt werden.
 */
export async function personas(browser: Browser, namen: readonly string[]): Promise<Personas> {
  const optionen = new Map(namen.map((n) => [n, loginOptionen(n)]));
  const sitzungen = new Map<string, string>();
  for (const [name, o] of optionen) {
    sitzungen.set(name, (await stelleSitzungSicher(browser, o)).sessionPfad);
  }
  return {
    async als(personaName, aktion) {
      const sessionPfad = sitzungen.get(personaName);
      if (!sessionPfad) {
        throw new Error(`Persona '${personaName}' wurde im Szenario nicht deklariert`);
      }
      const kontext = await browser.newContext({ storageState: sessionPfad });
      try {
        return await aktion(await kontext.newPage(), kontext);
      } finally {
        await kontext.close();
      }
    },
  };
}
