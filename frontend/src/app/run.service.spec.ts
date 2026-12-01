import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RunEvent } from './run';
import { RunService } from './run.service';
import { FakeEventSource, provideFakeEventSource } from './testing';

describe('RunService', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideFakeEventSource()],
    });
  });

  it('delivers events and closes the EventSource after the final status', () => {
    const received: RunEvent[] = [];
    let completed = false;
    TestBed.inject(RunService)
      .events('abc')
      .subscribe({ next: (e) => received.push(e), complete: () => (completed = true) });
    const source = FakeEventSource.instances[0];
    expect(source.url).toBe('/api/runs/abc/events');

    source.emit('status', { status: 'running' });
    source.emit('step', { name: 'A', status: 'started' });
    expect(source.closed).toBe(false);
    source.emit('status', { status: 'passed' });

    expect(received.map((e) => e.type)).toEqual(['status', 'step', 'status']);
    expect(source.closed).toBe(true);
    expect(completed).toBe(true);
  });

  it('starts in normal mode without dataMode and in data mode with it', () => {
    const service = TestBed.inject(RunService);
    const http = TestBed.inject(HttpTestingController);

    service.start('a').subscribe();
    expect(http.expectOne('/api/runs').request.body).toEqual({ scenarioId: 'a' });
    service.start('a', undefined, true).subscribe();
    expect(http.expectOne('/api/runs').request.body).toEqual({ scenarioId: 'a', dataMode: true });
  });

  it('sends the confirmation only when given', () => {
    const service = TestBed.inject(RunService);
    const http = TestBed.inject(HttpTestingController);

    service.start('a', undefined, false, true).subscribe();
    expect(http.expectOne('/api/runs').request.body).toEqual({ scenarioId: 'a', confirmed: true });
  });

  it('delivers reported results as event', () => {
    const received: RunEvent[] = [];
    TestBed.inject(RunService).events('abc').subscribe((e) => received.push(e));
    FakeEventSource.instances[0].emit('result', { kind: 'id', name: 'Antrag', value: '4711' });

    expect(received).toEqual([{ type: 'result', data: { kind: 'id', name: 'Antrag', value: '4711' } }]);
  });

  it('reports a lost connection as error and closes', () => {
    let error: unknown;
    TestBed.inject(RunService).events('abc').subscribe({ error: (e) => (error = e) });
    const source = FakeEventSource.instances[0];
    source.onerror?.();
    expect(error).toBeInstanceOf(Error);
    expect(source.closed).toBe(true);
  });

  it('closes the EventSource on unsubscribe', () => {
    const subscription = TestBed.inject(RunService).events('abc').subscribe();
    subscription.unsubscribe();
    expect(FakeEventSource.instances[0].closed).toBe(true);
  });

  it('calls the endpoints for run log, open undo entries, undo and discard', () => {
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(RunService);

    service.runLog('a b').subscribe();
    expect(http.expectOne('/api/runs/a%20b/run-log').request.method).toBe('GET');
    service.openUndo().subscribe();
    expect(http.expectOne('/api/runs/open-undo').request.method).toBe('GET');
    service.startUndo('x').subscribe();
    expect(http.expectOne('/api/runs/x/undo').request.method).toBe('POST');
    service.discardUndo('x').subscribe();
    expect(http.expectOne('/api/runs/x/undo/discard').request.method).toBe('POST');
  });

  it('delivers undo results from the live stream', () => {
    const received: RunEvent[] = [];
    TestBed.inject(RunService).events('abc').subscribe((e) => received.push(e));

    FakeEventSource.instances[0].emit('undo-result', { nr: 1, status: 'reverted' });

    expect(received.map((e) => e.type)).toEqual(['undo-result']);
  });
});
