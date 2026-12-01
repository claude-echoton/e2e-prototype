import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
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
});
