import { test } from '@playwright/test';

/** Fachlicher Schritt eines Szenarios. Der Reporter meldet ihn live an das Backend. */
export function step<T>(name: string, ausfuehren: () => Promise<T>): Promise<T> {
  return test.step(name, ausfuehren);
}
