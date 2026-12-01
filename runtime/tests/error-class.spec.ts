import { test, expect } from '@playwright/test';
import { classifyError, EnvironmentError } from '../src/index.js';

// Module seam test on the error classification, see README "Test-Konventionen".
const errorClassOf = (message: string, stack?: string) => classifyError({ message, stack });

test('Assertion with and without color codes', () => {
  expect(errorClassOf('Error: \u001b[2mexpect(\u001b[22m\u001b[31mreceived\u001b[39m\u001b[2m).\u001b[22mtoBe\u001b[2m(\u001b[22m')).toBe('assertion');
  expect(errorClassOf('Error: expect(received).toBe(expected) // Object.is equality')).toBe('assertion');
  expect(errorClassOf('Error: Timed out 5000ms waiting for expect(locator).toBeVisible()')).toBe('assertion');
  expect(errorClassOf('expect.soft(received).toEqual(expected)')).toBe('assertion');
});

test('Environment: unreachable, login, timeout', () => {
  expect(errorClassOf('page.goto: net::ERR_CONNECTION_REFUSED at http://app/')).toBe('environment');
  expect(errorClassOf('fetch failed: connect ECONNREFUSED 127.0.0.1:1')).toBe('environment');
  expect(errorClassOf('page.goto: Timeout 30000ms exceeded.')).toBe('environment');
  expect(errorClassOf('page.waitForURL: Timeout 15000ms exceeded.')).toBe('environment');
  expect(errorClassOf('Test timeout of 600000ms exceeded.')).toBe('environment');
  expect(errorClassOf('Login failed', 'EnvironmentError: Login failed\n at x')).toBe('environment');
  expect(classifyError(new EnvironmentError('Voraussetzung nicht erfüllt'))).toBe('environment');
});

test('Tool/test: selector and exception', () => {
  expect(errorClassOf('locator.click: Timeout 500ms exceeded.')).toBe('tool');
  expect(errorClassOf('Kaputter Szenariocode')).toBe('tool');
  expect(errorClassOf('TypeError: x is not a function')).toBe('tool');
  expect(errorClassOf('')).toBe('tool');
});
