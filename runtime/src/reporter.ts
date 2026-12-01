import type { FullResult, Reporter, TestCase, TestError, TestResult, TestStep } from '@playwright/test/reporter';
import { eventLine, type ErrorClass, type RunEvent } from './event.js';
import { DATA_READY_MARKER, isDataMode } from './data-mode.js';
import { classifyError, stripColors } from './error-class.js';

const MAX_MESSAGE = 2000;

const endsAtDataReady = (test: TestCase) =>
  test.annotations.some((a) => a.type === 'skip' && a.description === DATA_READY_MARKER);

/**
 * Reporter for Playwright Test: writes steps, logs and the end as JSON lines to stdout,
 * which the backend evaluates (format: ADR 0001, contract: `contract/v1/`).
 */
export default class BasisReporter implements Reporter {
  private error?: { errorClass: ErrorClass; message: string };
  private failures = new Map<string, TestError>();
  private tests = 0;
  private dataReached = false;

  printsToStdio(): boolean {
    return true;
  }

  onBegin(): void {
    this.send({ basis: 1, type: 'start' });
  }

  onStepBegin(_test: TestCase, _result: TestResult, step: TestStep): void {
    if (step.category !== 'test.step') return;
    this.send({ basis: 1, type: 'step', name: step.title, status: 'started' });
  }

  onStepEnd(_test: TestCase, _result: TestResult, step: TestStep): void {
    if (step.category !== 'test.step') return;
    this.send({
      basis: 1,
      type: 'step',
      name: step.title,
      status: step.error && !step.error.message?.includes(DATA_READY_MARKER) ? 'error' : 'ok',
      durationMs: Math.round(step.duration),
    });
  }

  onStdOut(chunk: string | Buffer): void {
    this.log('stdout', chunk);
  }

  onStdErr(chunk: string | Buffer): void {
    this.log('stderr', chunk);
  }

  onTestEnd(test: TestCase, result: TestResult): void {
    this.tests++;
    if (result.status === 'skipped' && endsAtDataReady(test)) {
      this.dataReached = true;
    }
    // A later retry overrides the failure of an earlier attempt
    if (result.status === 'passed' || result.status === 'skipped') {
      this.failures.delete(test.id);
      return;
    }
    this.failures.set(test.id, result.errors[0] ?? { message: `Test endete mit Status ${result.status}` });
  }

  onError(error: TestError): void {
    this.remember(error);
  }

  onEnd(result: FullResult): void {
    const first = this.failures.values().next();
    if (!first.done) this.remember(first.value);
    if (!this.error && result.status === 'passed' && this.tests === 0) {
      this.error = { errorClass: 'tool', message: 'Kein Test ausgeführt (Spec-Datei nicht gefunden oder leer)' };
    }
    if (!this.error && result.status === 'passed' && isDataMode() && !this.dataReached) {
      this.error = { errorClass: 'tool', message: 'Daten-Modus: Das Szenario hat dataReady() nicht erreicht' };
    }
    if (!this.error && result.status !== 'passed') {
      this.error = { errorClass: 'tool', message: `Lauf endete mit Status ${result.status}` };
    }
    this.send(
      this.error
        ? { basis: 1, type: 'end', status: 'failed', error: this.error }
        : { basis: 1, type: 'end', status: 'passed' },
    );
  }

  private remember(error: TestError): void {
    if (this.error) return;
    this.error = {
      errorClass: classifyError(error),
      message: stripColors(error.message ?? 'Unbekannter Fehler').slice(0, MAX_MESSAGE),
    };
  }

  private log(source: 'stdout' | 'stderr', chunk: string | Buffer): void {
    for (const line of chunk.toString().split('\n')) {
      if (line.trim()) this.send({ basis: 1, type: 'log', source, text: line });
    }
  }

  private send(event: RunEvent): void {
    process.stdout.write(eventLine(event));
  }
}
