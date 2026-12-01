import type { ErrorClass } from './event.js';

/** Environment not as expected: app or IdP unreachable, login failed, prerequisite missing. */
export class EnvironmentError extends Error {
  override name = 'EnvironmentError';
}

export interface ErrorInfo {
  message?: string;
  stack?: string;
}

// eslint-disable-next-line no-control-regex
const ANSI = /\u001b\[[0-9;]*m/g;

export function stripColors(text: string): string {
  return text.replace(ANSI, '');
}

const ASSERTION = /(^|\n)\s*(Error: )?(Timed out \d+ms waiting for )?expect(\.soft|\.poll)?\(/;
const TEST_TIMEOUT = /Test timeout of \d+ms exceeded/;
const NETWORK = /net::ERR_|ECONNREFUSED|ECONNRESET|ENOTFOUND|EAI_AGAIN|ETIMEDOUT/;
const NAVIGATION_TIMEOUT = /(page|frame)\.(goto|reload|waitForURL|waitForLoadState|goBack|goForward): Timeout/;

/**
 * Maps an error to its error class (GLOSSARY "Fehlerklasse"):
 * assertion (app behaviour deviates), environment (unreachable, login, timeout), otherwise tool/test (selector, exception).
 */
export function classifyError(error: ErrorInfo): ErrorClass {
  const text = stripColors(`${error.message ?? ''}\n${error.stack ?? ''}`);
  const head = stripColors(error.message ?? '');
  if (/EnvironmentError/.test(text)) return 'environment';
  if (TEST_TIMEOUT.test(head)) return 'environment';
  if (ASSERTION.test(head)) return 'assertion';
  if (NETWORK.test(head) || NAVIGATION_TIMEOUT.test(head)) return 'environment';
  return 'tool';
}
