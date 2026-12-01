import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { LaufEreignis } from './lauf';
import { LaufService } from './lauf.service';
import { FakeEventSource, fakeEventSourceBereitstellen } from './testen';

describe('LaufService', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), fakeEventSourceBereitstellen()],
    });
  });

  it('liefert Ereignisse und schließt die EventSource nach dem Endstatus', () => {
    const empfangen: LaufEreignis[] = [];
    let fertig = false;
    TestBed.inject(LaufService)
      .ereignisse('abc')
      .subscribe({ next: (e) => empfangen.push(e), complete: () => (fertig = true) });
    const quelle = FakeEventSource.alle[0];
    expect(quelle.url).toBe('/api/runs/abc/events');

    quelle.senden('status', { status: 'running' });
    quelle.senden('step', { name: 'A', status: 'started' });
    expect(quelle.geschlossen).toBe(false);
    quelle.senden('status', { status: 'passed' });

    expect(empfangen.map((e) => e.typ)).toEqual(['status', 'step', 'status']);
    expect(quelle.geschlossen).toBe(true);
    expect(fertig).toBe(true);
  });

  it('startet im normalen Modus ohne datenModus und im Daten-Modus mit', () => {
    const service = TestBed.inject(LaufService);
    const http = TestBed.inject(HttpTestingController);

    service.starten('a').subscribe();
    expect(http.expectOne('/api/runs').request.body).toEqual({ scenarioId: 'a' });
    service.starten('a', undefined, true).subscribe();
    expect(http.expectOne('/api/runs').request.body).toEqual({ scenarioId: 'a', dataMode: true });
  });

  it('sendet die Bestätigung nur, wenn sie gegeben ist', () => {
    const service = TestBed.inject(LaufService);
    const http = TestBed.inject(HttpTestingController);

    service.starten('a', undefined, false, true).subscribe();
    expect(http.expectOne('/api/runs').request.body).toEqual({ scenarioId: 'a', confirmed: true });
  });

  it('liefert gemeldete Ergebnisse als Ereignis', () => {
    const empfangen: LaufEreignis[] = [];
    TestBed.inject(LaufService).ereignisse('abc').subscribe((e) => empfangen.push(e));
    FakeEventSource.alle[0].senden('result', { kind: 'id', name: 'Antrag', value: '4711' });

    expect(empfangen).toEqual([{ typ: 'result', daten: { kind: 'id', name: 'Antrag', value: '4711' } }]);
  });

  it('meldet einen Verbindungsabbruch als Fehler und schließt', () => {
    let fehler: unknown;
    TestBed.inject(LaufService).ereignisse('abc').subscribe({ error: (e) => (fehler = e) });
    const quelle = FakeEventSource.alle[0];
    quelle.onerror?.();
    expect(fehler).toBeInstanceOf(Error);
    expect(quelle.geschlossen).toBe(true);
  });

  it('schließt die EventSource beim Abbestellen', () => {
    const abo = TestBed.inject(LaufService).ereignisse('abc').subscribe();
    abo.unsubscribe();
    expect(FakeEventSource.alle[0].geschlossen).toBe(true);
  });

  it('ruft die Endpunkte für Protokoll, offene Undo-Einträge, Undo und Verwerfen auf', () => {
    const http = TestBed.inject(HttpTestingController);
    const service = TestBed.inject(LaufService);

    service.protokoll('a b').subscribe();
    expect(http.expectOne('/api/runs/a%20b/run-log').request.method).toBe('GET');
    service.offeneUndo().subscribe();
    expect(http.expectOne('/api/runs/open-undo').request.method).toBe('GET');
    service.undoStarten('x').subscribe();
    expect(http.expectOne('/api/runs/x/undo').request.method).toBe('POST');
    service.undoVerwerfen('x').subscribe();
    expect(http.expectOne('/api/runs/x/undo/discard').request.method).toBe('POST');
  });

  it('liefert Undo-Ergebnisse aus dem Live-Strom', () => {
    const empfangen: LaufEreignis[] = [];
    TestBed.inject(LaufService).ereignisse('abc').subscribe((e) => empfangen.push(e));

    FakeEventSource.alle[0].senden('undo-result', { nr: 1, status: 'reverted' });

    expect(empfangen.map((e) => e.typ)).toEqual(['undo-result']);
  });
});
