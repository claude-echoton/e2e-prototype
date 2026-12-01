import type { Browser } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { chmod, mkdir, readFile, rename, rm, writeFile } from 'node:fs/promises';
import { dirname, join } from 'node:path';
import { UmgebungsFehler } from './fehlerklasse.js';

type StorageState = Awaited<ReturnType<import('@playwright/test').BrowserContext['storageState']>>;

export interface PersonaLoginOptionen {
  /** URL, die in der App under test den OIDC-Login auslöst. */
  loginUrl: string;
  benutzername: string;
  passwort: string;
  /** Ziel der `storageState`-Datei der Persona. */
  sessionPfad: string;
}

export interface Sitzung {
  sessionPfad: string;
  /** `true`, wenn ein Login gelaufen ist, `false`, wenn die gespeicherte Session weiterverwendet wurde. */
  neuAngemeldet: boolean;
}

/** Schreibt den `storageState` atomar und nur für den aktuellen Benutzer lesbar. */
async function schreibeSitzung(pfad: string, zustand: StorageState): Promise<void> {
  const verzeichnis = dirname(pfad);
  await mkdir(verzeichnis, { recursive: true, mode: 0o700 });
  await chmod(verzeichnis, 0o700);
  const temporaer = join(verzeichnis, `.${randomUUID()}.tmp`);
  try {
    await writeFile(temporaer, JSON.stringify(zustand), { mode: 0o600 });
    await rename(temporaer, pfad);
  } catch (fehler) {
    await rm(temporaer, { force: true });
    throw fehler;
  }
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
    try {
      await seite.goto(optionen.loginUrl);
      await seite.locator('#username').fill(optionen.benutzername, { timeout: 15_000 });
      await seite.locator('#password').fill(optionen.passwort);
      await seite.locator('#kc-login').click();
      await seite.waitForURL((url) => url.origin === appOrigin, { timeout: 15_000 });
    } catch (fehler) {
      // Bewusst ohne Ursache im Text: Fehlermeldungen von Playwright können eingegebene Werte enthalten.
      throw new UmgebungsFehler(
        `Login der Persona '${optionen.benutzername}' fehlgeschlagen (${fehler instanceof Error ? fehler.name : 'Fehler'})`,
      );
    }
    await schreibeSitzung(optionen.sessionPfad, await kontext.storageState());
    return optionen.sessionPfad;
  } finally {
    await kontext.close();
  }
}

/**
 * Eine gespeicherte Session gilt, wenn die App sie ohne Umleitung auf einen anderen Ursprung (den IdP) akzeptiert.
 * Fehlt die Datei, ist sie unlesbar oder die App nicht erreichbar, gilt sie als ungültig und der Login entscheidet.
 */
async function sitzungGueltig(browser: Browser, sessionPfad: string, appUrl: string): Promise<boolean> {
  let zustand: StorageState;
  try {
    zustand = JSON.parse(await readFile(sessionPfad, 'utf8')) as StorageState;
  } catch {
    return false;
  }
  try {
    const kontext = await browser.newContext({ storageState: zustand });
    try {
      const seite = await kontext.newPage();
      await seite.goto(appUrl, { timeout: 15_000 });
      return new URL(seite.url()).origin === new URL(appUrl).origin;
    } finally {
      await kontext.close();
    }
  } catch {
    return false;
  }
}

/** Liefert die gespeicherte Session der Persona, solange sie gültig ist, sonst nach einem neuen Login die frische. */
export async function stelleSitzungSicher(browser: Browser, optionen: PersonaLoginOptionen): Promise<Sitzung> {
  if (await sitzungGueltig(browser, optionen.sessionPfad, optionen.loginUrl)) {
    return { sessionPfad: optionen.sessionPfad, neuAngemeldet: false };
  }
  await loginPersona(browser, optionen);
  return { sessionPfad: optionen.sessionPfad, neuAngemeldet: true };
}
