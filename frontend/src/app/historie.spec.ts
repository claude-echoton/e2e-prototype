import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { App } from './app';
import { Historie } from './historie';
import { Lauf } from './lauf';
import { LaufService } from './lauf.service';
import { fakeEventSourceBereitstellen } from './testen';

function lauf(id: string, extra: Partial<Lauf> = {}): Lauf {
  return {
    id, szenarioId: 'a', szenarioVersion: 'abc123def456', paketVersion: '1.2.3', name: 'Maria', datenModus: false, status: 'bestanden',
    fehlerklasse: null, fehlermeldung: null, angelegtAm: '2026-12-01T08:30:00Z', gestartetAm: null, beendetAm: null,
    modus: 'lauf', undoVon: null,
    ...extra,
  };
}

describe('Historie', () => {
  it('zeigt Ergebnis, Zeitpunkt, Name sowie Szenario- und Paketversion', () => {
    const fixture = TestBed.createComponent(Historie);
    fixture.componentRef.setInput('laeufe', [lauf('1'), lauf('2', { name: null, szenarioVersion: null, status: 'fehlgeschlagen' })]);
    fixture.componentRef.setInput('titel', new Map([['a', 'Antrag anlegen']]));
    fixture.detectChanges();
    const zeilen = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr')).map((z) =>
      Array.from(z.querySelectorAll('td')).map((t) => t.textContent?.trim()),
    );
    expect(zeilen[0].slice(1)).toEqual(['Antrag anlegen', 'bestanden', 'Maria', 'abc123def456', '1.2.3']);
    expect(zeilen[0][0]).toMatch(/^01\.12\.2026 \d\d:\d\d$/);
    expect(zeilen[1].slice(2)).toEqual(['fehlgeschlagen', '–', '–', '1.2.3']);
  });

  it('nennt die Szenario-ID, wenn der Titel unbekannt ist, und meldet eine leere Historie', () => {
    const fixture = TestBed.createComponent(Historie);
    fixture.componentRef.setInput('laeufe', []);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('.leer')?.textContent).toContain('Noch keine Läufe');

    fixture.componentRef.setInput('laeufe', [lauf('1')]);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('tbody td:nth-child(2)')?.textContent).toBe('a');
  });
});

describe('Historie in der App', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideHttpClient(), provideHttpClientTesting(), fakeEventSourceBereitstellen()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  it('lädt die Historie und sendet das Namensfeld beim Start', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    http.expectOne('/api/szenarien').flush([
      { id: 'a', titel: 'Antrag anlegen', pfad: ['X', 'Y', 'Antrag anlegen'], tags: [], text: 't', datenModus: false, reversibilitaet: 'vollstaendig', verfuegbar: true, nichtVerfuegbarGrund: null },
    ]);
    http.expectOne('/api/laeufe/historie').flush([lauf('alt')]);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    expect(dom.querySelector('.historie tbody tr')?.textContent).toContain('Maria');

    const eingabe = dom.querySelector('input[name=name]') as HTMLInputElement;
    eingabe.value = '  Hans ';
    eingabe.dispatchEvent(new Event('input'));
    (dom.querySelector('button.start') as HTMLButtonElement).click();
    const start = http.expectOne('/api/laeufe');
    expect(start.request.body).toEqual({ szenarioId: 'a', name: 'Hans' });
    start.flush(lauf('neu', { name: 'Hans', status: 'wartend' }));
    http.match('/api/laeufe/historie').forEach((r) => r.flush([lauf('neu', { name: 'Hans' }), lauf('alt')]));
    fixture.detectChanges();
    expect(dom.querySelectorAll('.historie tbody tr').length).toBe(2);
  });

  it('startet ohne Name, wenn das Feld leer oder blank ist', () => {
    const service = TestBed.inject(LaufService);
    service.starten('a', '   ').subscribe();
    expect(http.expectOne('/api/laeufe').request.body).toEqual({ szenarioId: 'a' });
  });
});
