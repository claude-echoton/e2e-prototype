import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { App } from './app';
import { FakeEventSource, fakeEventSourceBereitstellen } from './testen';

const szenarien = [
  { id: 'a', titel: 'Antrag anlegen', pfad: ['Anträge', 'Erfassung', 'Antrag anlegen'], tags: ['smoke'], text: 'Der Antragsteller legt an.' },
  { id: 'b', titel: 'Antrag genehmigen', pfad: ['Anträge', 'Bearbeitung', 'Antrag genehmigen'], tags: [], text: 'Der Sachbearbeiter genehmigt.' },
];

describe('App', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideHttpClient(), provideHttpClientTesting(), fakeEventSourceBereitstellen()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  function starten() {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    return fixture;
  }

  it('zeigt die Überschrift der Basis', async () => {
    const fixture = starten();
    http.expectOne('/api/szenarien').flush([]);
    await fixture.whenStable();
    const dom = fixture.nativeElement as HTMLElement;
    expect(dom.querySelector('h1')?.textContent).toContain('Basis für fachliche Tests');
  });

  it('zeigt Bereich, Feature und Szenario als Baum', async () => {
    const fixture = starten();
    http.expectOne('/api/szenarien').flush(szenarien);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    const summaries = Array.from(dom.querySelectorAll('summary')).map((s) => s.textContent?.trim());
    expect(summaries).toEqual(['Anträge', 'Erfassung', 'Bearbeitung']);
    const buttons = Array.from(dom.querySelectorAll('button.szenario')).map((b) => b.textContent?.trim());
    expect(buttons).toEqual(['Antrag anlegen', 'Antrag genehmigen']);
  });

  it('zeigt den Szenariotext als Beschreibung nach Auswahl', async () => {
    const fixture = starten();
    http.expectOne('/api/szenarien').flush(szenarien);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    (dom.querySelector('button.szenario') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(dom.querySelector('h2')?.textContent).toContain('Antrag anlegen');
    expect(dom.querySelector('.beschreibung')?.textContent).toContain('Der Antragsteller legt an.');
    expect(dom.querySelector('.tags')?.textContent).toContain('smoke');
  });

  it('meldet einen Ladefehler', async () => {
    const fixture = starten();
    http.expectOne('/api/szenarien').flush('x', { status: 500, statusText: 'Fehler' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('[role=alert]')?.textContent).toContain('nicht geladen');
  });

  it('Smoke: lädt die Liste, startet einen Lauf und zeigt Schritte, Ergebnis und Fehlerklasse', async () => {
    const fixture = starten();
    http.expectOne('/api/szenarien').flush(szenarien);
    http.expectOne('/api/laeufe/letzte').flush([
      {
        id: 'alt', szenarioId: 'b', paketVersion: '1', name: null, status: 'bestanden', fehlerklasse: null,
        fehlermeldung: null, angelegtAm: '2026-12-01T08:30:00Z', gestartetAm: null, beendetAm: null,
      },
    ]);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;

    const infos = Array.from(dom.querySelectorAll('.lauf-info')).map((i) => i.textContent?.trim());
    expect(infos[0]).toBe('noch nicht gelaufen');
    expect(infos[1]).toContain('bestanden, letzter Lauf');

    (dom.querySelector('button.start') as HTMLButtonElement).click();
    const start = http.expectOne('/api/laeufe');
    expect(start.request.body).toEqual({ szenarioId: 'a' });
    start.flush({
      id: 'neu', szenarioId: 'a', paketVersion: '1', name: null, status: 'wartend', fehlerklasse: null,
      fehlermeldung: null, angelegtAm: '2026-12-01T09:00:00Z', gestartetAm: null, beendetAm: null,
    });
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const quelle = FakeEventSource.alle[0];
    expect(quelle.url).toBe('/api/laeufe/neu/ereignisse');
    quelle.senden('status', { status: 'laeuft' });
    quelle.senden('schritt', { name: 'Antrag anlegen', status: 'gestartet' });
    fixture.detectChanges();
    expect(dom.querySelector('.lauf-status')?.textContent).toBe('läuft');
    expect(dom.querySelector('.schritte li')?.textContent).toContain('läuft');

    quelle.senden('undo', { nr: 1, objektTyp: 'antrag', id: '4711', handler: 'undo/antrag.ts', params: {} });
    fixture.detectChanges();
    expect(dom.querySelector('.objekte li')?.textContent).toBe('antrag 4711');

    quelle.senden('schritt', { name: 'Antrag anlegen', status: 'fehler', dauerMs: 3 });
    quelle.senden('status', { status: 'fehlgeschlagen', fehlerklasse: 'assertion', fehlermeldung: 'Status weicht ab' });
    fixture.detectChanges();
    expect(dom.querySelector('.schritte li')?.textContent).toContain('Fehler');
    expect(dom.querySelector('.fehlerklasse')?.textContent).toContain('Fachlicher Fehler');
    expect(dom.querySelector('.fehlermeldung')?.textContent).toBe('Status weicht ab');
    expect(quelle.geschlossen).toBe(true);

    http.expectOne('/api/laeufe/letzte').flush([]);
  });

  it('meldet einen fehlgeschlagenen Start', async () => {
    const fixture = starten();
    http.expectOne('/api/szenarien').flush(szenarien);
    http.expectOne('/api/laeufe/letzte').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    (dom.querySelector('button.start') as HTMLButtonElement).click();
    http.expectOne('/api/laeufe').flush('x', { status: 409, statusText: 'Konflikt' });
    fixture.detectChanges();
    expect(dom.querySelector('[role=alert]')?.textContent).toContain('nicht gestartet');
  });

  it('sperrt weitere Starts bis der Lauf beendet ist', async () => {
    const fixture = starten();
    http.expectOne('/api/szenarien').flush(szenarien);
    http.expectOne('/api/laeufe/letzte').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    (dom.querySelector('button.start') as HTMLButtonElement).click();
    http
      .expectOne('/api/laeufe')
      .flush({ id: 'neu', szenarioId: 'a', paketVersion: '1', name: null, status: 'wartend', fehlerklasse: null,
        fehlermeldung: null, angelegtAm: '2026-12-01T09:00:00Z', gestartetAm: null, beendetAm: null });
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const buttons = () => Array.from(dom.querySelectorAll('button.start')) as HTMLButtonElement[];
    expect(buttons().every((b) => b.disabled)).toBe(true);

    FakeEventSource.alle[0].senden('status', { status: 'bestanden' });
    fixture.detectChanges();
    http.expectOne('/api/laeufe/letzte').flush([]);
    fixture.detectChanges();
    expect(buttons().every((b) => !b.disabled)).toBe(true);
  });
});
