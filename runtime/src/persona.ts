import type { Browser } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { chmod, mkdir, readFile, rename, rm, writeFile } from 'node:fs/promises';
import { dirname, join } from 'node:path';
import { EnvironmentError } from './error-class.js';

type StorageState = Awaited<ReturnType<import('@playwright/test').BrowserContext['storageState']>>;

export interface PersonaLoginOptions {
  /** URL that triggers the OIDC login in the app under test. */
  loginUrl: string;
  username: string;
  password: string;
  sessionPath: string;
}

export interface Session {
  sessionPath: string;
  /** `true` if a login ran, `false` if the stored session was reused. */
  newlySignedIn: boolean;
}

/** Writes the `storageState` atomically and readable only by the current user. */
async function writeSession(path: string, state: StorageState): Promise<void> {
  const directory = dirname(path);
  await mkdir(directory, { recursive: true, mode: 0o700 });
  await chmod(directory, 0o700);
  const temporary = join(directory, `.${randomUUID()}.tmp`);
  try {
    await writeFile(temporary, JSON.stringify(state), { mode: 0o600 });
    await rename(temporary, path);
  } catch (error) {
    await rm(temporary, { force: true });
    throw error;
  }
}

/**
 * Signs a persona in through the real OIDC login form and stores the session as `storageState`.
 * The login runs in a dedicated context without tracing so the password never ends up in a trace.
 */
export async function loginPersona(browser: Browser, options: PersonaLoginOptions): Promise<string> {
  const context = await browser.newContext();
  try {
    const page = await context.newPage();
    const appOrigin = new URL(options.loginUrl).origin;
    try {
      await page.goto(options.loginUrl);
      await page.locator('#username').fill(options.username, { timeout: 15_000 });
      await page.locator('#password').fill(options.password);
      await page.locator('#kc-login').click();
      await page.waitForURL((url) => url.origin === appOrigin, { timeout: 15_000 });
    } catch (error) {
      // Deliberately omits the cause: Playwright error messages can contain entered values.
      throw new EnvironmentError(
        `Login der Persona '${options.username}' fehlgeschlagen (${error instanceof Error ? error.name : 'Fehler'})`,
      );
    }
    await writeSession(options.sessionPath, await context.storageState());
    return options.sessionPath;
  } finally {
    await context.close();
  }
}

/**
 * A stored session is valid if the app accepts it without redirecting to a different origin (the IdP).
 * If the file is missing, unreadable or the app is unreachable, it counts as invalid and the login decides.
 */
async function isSessionValid(browser: Browser, sessionPath: string, appUrl: string): Promise<boolean> {
  let state: StorageState;
  try {
    state = JSON.parse(await readFile(sessionPath, 'utf8')) as StorageState;
  } catch {
    return false;
  }
  try {
    const context = await browser.newContext({ storageState: state });
    try {
      const page = await context.newPage();
      await page.goto(appUrl, { timeout: 15_000 });
      return new URL(page.url()).origin === new URL(appUrl).origin;
    } finally {
      await context.close();
    }
  } catch {
    return false;
  }
}

/** Returns the persona's stored session while it is valid, otherwise the fresh one after a new login. */
export async function ensureSession(browser: Browser, options: PersonaLoginOptions): Promise<Session> {
  if (await isSessionValid(browser, options.sessionPath, options.loginUrl)) {
    return { sessionPath: options.sessionPath, newlySignedIn: false };
  }
  await loginPersona(browser, options);
  return { sessionPath: options.sessionPath, newlySignedIn: true };
}
