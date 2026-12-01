import { test, expect } from '@playwright/test';
import { classifyError, EnvironmentError } from '../src/index.js';

// Modul-Seam-Test an der Fehlerklassifikation, siehe README "Test-Konventionen".
const klasse = (message: string, stack?: string) => classifyError({ message, stack });

test('Assertion mit und ohne Farbcodes', () => {
  expect(klasse('Error: \u001b[2mexpect(\u001b[22m\u001b[31mreceived\u001b[39m\u001b[2m).\u001b[22mtoBe\u001b[2m(\u001b[22m')).toBe('assertion');
  expect(klasse('Error: expect(received).toBe(expected) // Object.is equality')).toBe('assertion');
  expect(klasse('Error: Timed out 5000ms waiting for expect(locator).toBeVisible()')).toBe('assertion');
  expect(klasse('expect.soft(received).toEqual(expected)')).toBe('assertion');
});

test('Umgebung: nicht erreichbar, Login, Zeitlimit', () => {
  expect(klasse('page.goto: net::ERR_CONNECTION_REFUSED at http://app/')).toBe('environment');
  expect(klasse('fetch failed: connect ECONNREFUSED 127.0.0.1:1')).toBe('environment');
  expect(klasse('page.goto: Timeout 30000ms exceeded.')).toBe('environment');
  expect(klasse('page.waitForURL: Timeout 15000ms exceeded.')).toBe('environment');
  expect(klasse('Test timeout of 600000ms exceeded.')).toBe('environment');
  expect(klasse('Login fehlgeschlagen', 'EnvironmentError: Login fehlgeschlagen\n at x')).toBe('environment');
  expect(classifyError(new EnvironmentError('Voraussetzung nicht erfüllt'))).toBe('environment');
});

test('Tool/Test: Selektor und Exception', () => {
  expect(klasse('locator.click: Timeout 500ms exceeded.')).toBe('tool');
  expect(klasse('Kaputter Szenariocode')).toBe('tool');
  expect(klasse('TypeError: x is not a function')).toBe('tool');
  expect(klasse('')).toBe('tool');
});
