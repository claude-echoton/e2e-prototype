import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { App } from './app';
import { RunHistory } from './history';
import { Run } from './run';
import { RunService } from './run.service';
import { openTabByLabel, selectScenarioAt, provideFakeEventSource } from './testing';

function run(id: string, extra: Partial<Run> = {}): Run {
  return {
    id, scenarioId: 'a', scenarioVersion: 'abc123def456', packageVersion: '1.2.3', name: 'Maria', dataMode: false, status: 'passed',
    errorClass: null, errorMessage: null, createdAt: '2026-12-01T08:30:00Z', startedAt: null, finishedAt: null,
    mode: 'run', undoOf: null,
    ...extra,
  };
}

describe('RunHistory', () => {
  it('shows result, time, name as well as scenario and package version', () => {
    const fixture = TestBed.createComponent(RunHistory);
    fixture.componentRef.setInput('runs', [run('1'), run('2', { name: null, scenarioVersion: null, status: 'failed' })]);
    fixture.componentRef.setInput('titles', new Map([['a', 'Antrag anlegen']]));
    fixture.detectChanges();
    const rows = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr')).map((row) =>
      Array.from(row.querySelectorAll('td')).map((t) => t.textContent?.trim()),
    );
    expect(rows[0].slice(1)).toEqual(['Antrag anlegen', 'bestanden', 'Maria', 'abc123def456', '1.2.3']);
    expect(rows[0][0]).toMatch(/^01\.12\.2026 \d\d:\d\d$/);
    expect(rows[1].slice(2)).toEqual(['fehlgeschlagen', '–', '–', '1.2.3']);
  });

  it('shows the scenario ID when the title is unknown and reports an empty history', () => {
    const fixture = TestBed.createComponent(RunHistory);
    fixture.componentRef.setInput('runs', []);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('.empty')?.textContent).toContain('Noch keine Läufe');

    fixture.componentRef.setInput('runs', [run('1')]);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('tbody td:nth-child(2)')?.textContent).toBe('a');
  });
});

describe('history in the App', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideFakeEventSource()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  it('loads the history and sends the name field on start', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    http.expectOne('/api/scenarios').flush([
      { id: 'a', title: 'Antrag anlegen', path: ['X', 'Y', 'Antrag anlegen'], tags: [], text: 't', dataMode: false, reversibility: 'full', available: true, unavailableReason: null },
    ]);
    http.expectOne('/api/runs/history').flush([run('alt')]);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    await openTabByLabel(fixture, 'Historie');
    expect(dom.querySelector('.history tbody tr')?.textContent).toContain('Maria');

    await openTabByLabel(fixture, 'Szenarien');
    selectScenarioAt(fixture);
    const input = dom.querySelector('input[name=name]') as HTMLInputElement;
    input.value = '  Hans ';
    input.dispatchEvent(new Event('input'));
    (dom.querySelector('button.start') as HTMLButtonElement).click();
    const start = http.expectOne('/api/runs');
    expect(start.request.body).toEqual({ scenarioId: 'a', name: 'Hans' });
    start.flush(run('neu', { name: 'Hans', status: 'waiting' }));
    http.match('/api/runs/history').forEach((r) => r.flush([run('neu', { name: 'Hans' }), run('alt')]));
    await openTabByLabel(fixture, 'Historie');
    expect(dom.querySelectorAll('.history tbody tr').length).toBe(2);
  });

  it('starts without a name when the field is empty or blank', () => {
    const service = TestBed.inject(RunService);
    service.start('a', '   ').subscribe();
    expect(http.expectOne('/api/runs').request.body).toEqual({ scenarioId: 'a' });
  });
});
