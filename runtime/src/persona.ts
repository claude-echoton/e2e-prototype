import type { Browser } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { chmod, mkdir, readFile, rename, rm, writeFile } from 'node:fs/promises';
import { dirname, join } from 'node:path';
import { EnvironmentError } from './fehlerklasse.js';

type StorageState = Awaited<ReturnType<import('@playwright/test').BrowserContext['storageState']>>;

export interface PersonaLoginOptions {
  /** URL, die in der App under test den OIDC-Login auslöst. */
  loginUrl: string;
  username: string;
  password: string;
  /** Ziel der `storageState`-Datei der Persona. */
  sessionPath: string;
}

export interface Session {
  sessionPath: string;
  /** `true`, wenn ein Login gelaufen ist, `false`, wenn die gespeicherte Session weiterverwendet wurde. */
  newlySignedIn: boolean;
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
export async function loginPersona(browser: Browser, optionen: PersonaLoginOptions): Promise<string> {
  const kontext = await browser.newContext();
  try {
    const seite = await kontext.newPage();
    const appOrigin = new URL(optionen.loginUrl).origin;
    try {
      await seite.goto(optionen.loginUrl);
      await seite.locator('#username').fill(optionen.username, { timeout: 15_000 });
      await seite.locator('#password').fill(optionen.password);
      await seite.locator('#kc-login').click();
      await seite.waitForURL((url) => url.origin === appOrigin, { timeout: 15_000 });
    } catch (fehler) {
      // Bewusst ohne Ursache im Text: Fehlermeldungen von Playwright können eingegebene Werte enthalten.
      throw new EnvironmentError(
        `Login der Persona '${optionen.username}' fehlgeschlagen (${fehler instanceof Error ? fehler.name : 'Fehler'})`,
      );
    }
    await schreibeSitzung(optionen.sessionPath, await kontext.storageState());
    return optionen.sessionPath;
  } finally {
    await kontext.close();
  }
}

/**
 * Eine gespeicherte Session gilt, wenn die App sie ohne Umleitung auf einen anderen Ursprung (den IdP) akzeptiert.
 * Fehlt die Datei, ist sie unlesbar oder die App nicht erreichbar, gilt sie als ungültig und der Login entscheidet.
 */
async function sitzungGueltig(browser: Browser, sessionPath: string, appUrl: string): Promise<boolean> {
  let zustand: StorageState;
  try {
    zustand = JSON.parse(await readFile(sessionPath, 'utf8')) as StorageState;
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
export async function ensureSession(browser: Browser, optionen: PersonaLoginOptions): Promise<Session> {
  if (await sitzungGueltig(browser, optionen.sessionPath, optionen.loginUrl)) {
    return { sessionPath: optionen.sessionPath, newlySignedIn: false };
  }
  await loginPersona(browser, optionen);
  return { sessionPath: optionen.sessionPath, newlySignedIn: true };
}
