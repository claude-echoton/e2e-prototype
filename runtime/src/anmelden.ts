import type { Browser } from '@playwright/test';
import { join } from 'node:path';
import { loginPersona } from './persona.js';
import { laufKonfiguration, persona } from './umgebung.js';

/**
 * Meldet die konfigurierte Persona über die OIDC-Login-Maske an der App under test an und liefert den
 * Pfad des `storageState`, mit dem das Szenario einen Browser-Kontext öffnet.
 */
export async function anmelden(browser: Browser, personaName: string): Promise<string> {
  const konfig = laufKonfiguration();
  const p = persona(konfig, personaName);
  return loginPersona(browser, {
    loginUrl: konfig.appUrl,
    benutzername: p.benutzername,
    passwort: p.passwort,
    sessionPfad: join(konfig.sessionsPfad, `${p.name}.json`),
  });
}
