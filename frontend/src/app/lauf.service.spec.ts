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
    expect(quelle.url).toBe('/api/laeufe/abc/ereignisse');

    quelle.senden('status', { status: 'laeuft' });
    quelle.senden('schritt', { name: 'A', status: 'gestartet' });
    expect(quelle.geschlossen).toBe(false);
    quelle.senden('status', { status: 'bestanden' });

    expect(empfangen.map((e) => e.typ)).toEqual(['status', 'schritt', 'status']);
    expect(quelle.geschlossen).toBe(true);
    expect(fertig).toBe(true);
  });

  it('startet im normalen Modus ohne datenModus und im Daten-Modus mit', () => {
    const service = TestBed.inject(LaufService);
    const http = TestBed.inject(HttpTestingController);

    service.starten('a').subscribe();
    expect(http.expectOne('/api/laeufe').request.body).toEqual({ szenarioId: 'a' });
    service.starten('a', undefined, true).subscribe();
    expect(http.expectOne('/api/laeufe').request.body).toEqual({ szenarioId: 'a', datenModus: true });
  });

  it('sendet die Bestätigung nur, wenn sie gegeben ist', () => {
    const service = TestBed.inject(LaufService);
    const http = TestBed.inject(HttpTestingController);

    service.starten('a', undefined, false, true).subscribe();
    expect(http.expectOne('/api/laeufe').request.body).toEqual({ szenarioId: 'a', bestaetigt: true });
  });

  it('liefert gemeldete Ergebnisse als Ereignis', () => {
    const empfangen: LaufEreignis[] = [];
    TestBed.inject(LaufService).ereignisse('abc').subscribe((e) => empfangen.push(e));
    FakeEventSource.alle[0].senden('ergebnis', { art: 'id', name: 'Antrag', wert: '4711' });

    expect(empfangen).toEqual([{ typ: 'ergebnis', daten: { art: 'id', name: 'Antrag', wert: '4711' } }]);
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
    expect(http.expectOne('/api/laeufe/a%20b/protokoll').request.method).toBe('GET');
    service.offeneUndo().subscribe();
    expect(http.expectOne('/api/laeufe/offene-undo').request.method).toBe('GET');
    service.undoStarten('x').subscribe();
    expect(http.expectOne('/api/laeufe/x/undo').request.method).toBe('POST');
    service.undoVerwerfen('x').subscribe();
    expect(http.expectOne('/api/laeufe/x/undo/verwerfen').request.method).toBe('POST');
  });

  it('liefert Undo-Ergebnisse aus dem Live-Strom', () => {
    const empfangen: LaufEreignis[] = [];
    TestBed.inject(LaufService).ereignisse('abc').subscribe((e) => empfangen.push(e));

    FakeEventSource.alle[0].senden('undo-ergebnis', { nr: 1, status: 'zurueckgebaut' });

    expect(empfangen.map((e) => e.typ)).toEqual(['undo-ergebnis']);
  });
});
