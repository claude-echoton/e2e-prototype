import type { Browser } from '@playwright/test';

export interface PersonaLoginOptionen {
  /** URL, die in der App under test den OIDC-Login auslöst. */
  loginUrl: string;
  benutzername: string;
  passwort: string;
  /** Ziel der `storageState`-Datei der Persona. */
  sessionPfad: string;
}

/**
 * Meldet eine Persona über die echte OIDC-Login-Maske an und speichert die Session als `storageState`.
 * Der Login läuft in einem eigenen Kontext ohne Tracing, damit das Passwort nie im Trace landet.
 */
export async function loginPersona(browser: Browser, optionen: PersonaLoginOptionen): Promise<string> {
  const kontext = await browser.newContext();
  try {
    const seite = await kontext.newPage();
    const appOrigin = new URL(optionen.loginUrl).origin;
    await seite.goto(optionen.loginUrl);
    await seite.locator('#username').fill(optionen.benutzername);
    await seite.locator('#password').fill(optionen.passwort);
    await seite.locator('#kc-login').click();
    await seite.waitForURL((url) => url.origin === appOrigin, { timeout: 15_000 });
    await kontext.storageState({ path: optionen.sessionPfad });
    return optionen.sessionPfad;
  } finally {
    await kontext.close();
  }
}
