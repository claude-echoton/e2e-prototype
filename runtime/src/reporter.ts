import type { FullResult, Reporter, TestCase, TestError, TestResult, TestStep } from '@playwright/test/reporter';
import { ereignisZeile, type ErrorClass, type RunEvent } from './ereignis.js';
import { DATEN_BEREIT_MARKE, istDatenModus } from './datenmodus.js';
import { classifyError, ohneFarben } from './fehlerklasse.js';

const MAX_NACHRICHT = 2000;

const endetAmDataReady = (test: TestCase) =>
  test.annotations.some((a) => a.type === 'skip' && a.description === DATEN_BEREIT_MARKE);

/**
 * Reporter für Playwright Test: schreibt Schritte, Logs und das Ende als JSON-Zeilen auf stdout,
 * die das Backend auswertet (Format: ADR 0001, Vertrag: `contract/v1/`).
 */
export default class BasisReporter implements Reporter {
  private fehler?: { errorClass: ErrorClass; message: string };
  private fehlschlaege = new Map<string, TestError>();
  private tests = 0;
  private datenBereit = false;

  printsToStdio(): boolean {
    return true;
  }

  onBegin(): void {
    this.senden({ basis: 1, type: 'start' });
  }

  onStepBegin(_test: TestCase, _result: TestResult, step: TestStep): void {
    if (step.category !== 'test.step') return;
    this.senden({ basis: 1, type: 'step', name: step.title, status: 'started' });
  }

  onStepEnd(_test: TestCase, _result: TestResult, step: TestStep): void {
    if (step.category !== 'test.step') return;
    this.senden({
      basis: 1,
      type: 'step',
      name: step.title,
      status: step.error && !step.error.message?.includes(DATEN_BEREIT_MARKE) ? 'error' : 'ok',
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
    if (result.status === 'skipped' && endetAmDataReady(test)) {
      this.datenBereit = true;
    }
    // Ein späterer Versuch (Retry) überschreibt den Fehlschlag eines früheren
    if (result.status === 'passed' || result.status === 'skipped') {
      this.fehlschlaege.delete(test.id);
      return;
    }
    this.fehlschlaege.set(test.id, result.errors[0] ?? { message: `Test endete mit Status ${result.status}` });
  }

  onError(error: TestError): void {
    this.merke(error);
  }

  onEnd(result: FullResult): void {
    const erster = this.fehlschlaege.values().next();
    if (!erster.done) this.merke(erster.value);
    if (!this.fehler && result.status === 'passed' && this.tests === 0) {
      this.fehler = { errorClass: 'tool', message: 'Kein Test ausgeführt (Spec-Datei nicht gefunden oder leer)' };
    }
    if (!this.fehler && result.status === 'passed' && istDatenModus() && !this.datenBereit) {
      this.fehler = { errorClass: 'tool', message: 'Daten-Modus: Das Szenario hat dataReady() nicht erreicht' };
    }
    if (!this.fehler && result.status !== 'passed') {
      this.fehler = { errorClass: 'tool', message: `Lauf endete mit Status ${result.status}` };
    }
    this.senden(
      this.fehler
        ? { basis: 1, type: 'end', status: 'failed', error: this.fehler }
        : { basis: 1, type: 'end', status: 'passed' },
    );
  }

  private merke(fehler: TestError): void {
    if (this.fehler) return;
    this.fehler = {
      errorClass: classifyError(fehler),
      message: ohneFarben(fehler.message ?? 'Unbekannter Fehler').slice(0, MAX_NACHRICHT),
    };
  }

  private log(quelle: 'stdout' | 'stderr', chunk: string | Buffer): void {
    for (const zeile of chunk.toString().split('\n')) {
      if (zeile.trim()) this.senden({ basis: 1, type: 'log', source: quelle, text: zeile });
    }
  }

  private senden(ereignis: RunEvent): void {
    process.stdout.write(ereignisZeile(ereignis));
  }
}
