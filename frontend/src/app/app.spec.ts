import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { App } from './app';

const szenarien = [
  { id: 'a', titel: 'Antrag anlegen', pfad: ['Anträge', 'Erfassung', 'Antrag anlegen'], tags: ['smoke'], text: 'Der Antragsteller legt an.' },
  { id: 'b', titel: 'Antrag genehmigen', pfad: ['Anträge', 'Bearbeitung', 'Antrag genehmigen'], tags: [], text: 'Der Sachbearbeiter genehmigt.' },
];

describe('App', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideHttpClient(), provideHttpClientTesting()],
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
});
