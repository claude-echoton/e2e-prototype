import { test } from '@playwright/test';

/** Business step of a scenario. The reporter streams it live to the backend. */
export function step<T>(name: string, body: () => Promise<T>): Promise<T> {
  return test.step(name, body);
}
