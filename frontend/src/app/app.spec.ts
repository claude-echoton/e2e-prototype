import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { App } from './app';
import { FakeEventSource, provideFakeEventSource } from './testing';

const scenarios = [
  { id: 'a', title: 'Antrag anlegen', path: ['Anträge', 'Erfassung', 'Antrag anlegen'], tags: ['smoke'], text: 'Der Antragsteller legt an.', dataMode: true, reversibility: 'full', available: true, unavailableReason: null, status: 'released', outdated: false },
  { id: 'b', title: 'Antrag genehmigen', path: ['Anträge', 'Bearbeitung', 'Antrag genehmigen'], tags: [], text: 'Der Sachbearbeiter genehmigt.', dataMode: false, reversibility: 'partial', available: true, unavailableReason: null, status: 'released', outdated: false },
];

describe('App', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideFakeEventSource()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  function createApp() {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    return fixture;
  }

  it('shows the heading of the basis', async () => {
    const fixture = createApp();
    http.expectOne('/api/scenarios').flush([]);
    await fixture.whenStable();
    const dom = fixture.nativeElement as HTMLElement;
    expect(dom.querySelector('h1')?.textContent).toContain('Basis für fachliche Tests');
  });

  it('shows area, feature and scenario as a tree', async () => {
    const fixture = createApp();
    http.expectOne('/api/scenarios').flush(scenarios);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    const summaries = Array.from(dom.querySelectorAll('summary')).map((s) => s.textContent?.trim());
    expect(summaries).toEqual(['Anträge', 'Erfassung', 'Bearbeitung']);
    const buttons = Array.from(dom.querySelectorAll('button.scenario')).map((b) => b.textContent?.trim());
    expect(buttons).toEqual(['Antrag anlegen', 'Antrag genehmigen']);
  });

  it('marks drafts and outdated code', async () => {
    const fixture = createApp();
    http.expectOne('/api/scenarios').flush([
      { ...scenarios[0], status: 'draft' },
      { ...scenarios[1], outdated: true },
    ]);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    expect(dom.querySelector('.badge.draft')?.textContent).toContain('Entwurf');
    expect(dom.querySelectorAll('.badge.outdated')).toHaveLength(1);
    expect(dom.querySelector('.badge.outdated')?.textContent).toContain('Code veraltet');
  });

  it('shows no badge for released, current code', async () => {
    const fixture = createApp();
    http.expectOne('/api/scenarios').flush(scenarios);
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('.badge')).toBeNull();
  });

  it('warns about a missing undo handler', async () => {
    const fixture = createApp();
    http.expectOne('/api/scenarios').flush(scenarios);
    http.expectOne('/api/package').flush({
      name: 'p', version: '1.0.0', runtime: '>=0.1.0', runtimeVersion: '0.1.0',
      warnings: ["Undo-Handler 'undo/alt.ts' fehlt im Paket, 1 offener Eintrag in 1 Lauf lassen sich nicht zurückbauen"],
    });
    await fixture.whenStable();
    fixture.detectChanges();
    const warning = (fixture.nativeElement as HTMLElement).querySelector('.package-warning');
    expect(warning?.textContent).toContain("Undo-Handler 'undo/alt.ts' fehlt im Paket");
  });

  it('shows no package warning without notices or when the request fails', async () => {
    const fixture = createApp();
    http.expectOne('/api/scenarios').flush(scenarios);
    http.expectOne('/api/package').flush('kaputt', { status: 500, statusText: 'Fehler' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('.package-warning')).toBeNull();
  });

  it('shows the scenario text as description after selection', async () => {
    const fixture = createApp();
    http.expectOne('/api/scenarios').flush(scenarios);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    (dom.querySelector('button.scenario') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(dom.querySelector('h2')?.textContent).toContain('Antrag anlegen');
    expect(dom.querySelector('.description')?.textContent).toContain('Der Antragsteller legt an.');
    expect(dom.querySelector('.tags')?.textContent).toContain('smoke');
  });

  it('reports a load error', async () => {
    const fixture = createApp();
    http.expectOne('/api/scenarios').flush('x', { status: 500, statusText: 'Fehler' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('[role=alert]')?.textContent).toContain('nicht geladen');
  });

  it('smoke: loads the list, starts a run and shows steps, result and error class', async () => {
    const fixture = createApp();
    http.expectOne('/api/scenarios').flush(scenarios);
    http.expectOne('/api/runs/latest').flush([
      {
        id: 'alt', scenarioId: 'b', packageVersion: '1', name: null, status: 'passed', errorClass: null,
        errorMessage: null, createdAt: '2026-12-01T08:30:00Z', startedAt: null, finishedAt: null,
      },
    ]);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;

    const infos = Array.from(dom.querySelectorAll('.run-info')).map((i) => i.textContent?.trim());
    expect(infos[0]).toBe('noch nicht gelaufen');
    expect(infos[1]).toContain('bestanden, letzter Lauf');

    (dom.querySelector('button.start') as HTMLButtonElement).click();
    const start = http.expectOne('/api/runs');
    expect(start.request.body).toEqual({ scenarioId: 'a' });
    start.flush({
      id: 'neu', scenarioId: 'a', packageVersion: '1', name: null, status: 'waiting', errorClass: null,
      errorMessage: null, createdAt: '2026-12-01T09:00:00Z', startedAt: null, finishedAt: null,
    });
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const source = FakeEventSource.instances[0];
    expect(source.url).toBe('/api/runs/neu/events');
    source.emit('status', { status: 'running' });
    source.emit('step', { name: 'Antrag anlegen', status: 'started' });
    fixture.detectChanges();
    expect(dom.querySelector('.run-status')?.textContent).toBe('läuft');
    expect(dom.querySelector('.steps li')?.textContent).toContain('läuft');

    source.emit('undo', { nr: 1, objectType: 'antrag', id: '4711', handler: 'undo/antrag.ts', params: {} });
    fixture.detectChanges();
    expect(dom.querySelector('.objects li')?.textContent?.trim()).toBe('antrag 4711');

    source.emit('step', { name: 'Antrag anlegen', status: 'error', durationMs: 3 });
    source.emit('status', { status: 'failed', errorClass: 'assertion', errorMessage: 'Status weicht ab' });
    fixture.detectChanges();
    expect(dom.querySelector('.steps li')?.textContent).toContain('Fehler');
    expect(dom.querySelector('.error-class')?.textContent).toContain('Fachlicher Fehler');
    expect(dom.querySelector('.error-message')?.textContent).toBe('Status weicht ab');
    expect(source.closed).toBe(true);

    http.expectOne('/api/config').flush({ supportEmail: 'support@echoton.example' });
    fixture.detectChanges();
    expect(dom.querySelector('.report-notice')?.textContent).toContain('Session-Cookies und Tokens');
    expect(dom.querySelector('.report-notice')?.textContent).toContain('fachliche Daten');
    const download = dom.querySelector('a.report-download') as HTMLAnchorElement;
    expect(download.getAttribute('href')).toBe('/api/runs/neu/report');
    expect(download.hasAttribute('download')).toBe(true);
    const mail = (dom.querySelector('a.report-mail') as HTMLAnchorElement).getAttribute('href') ?? '';
    expect(mail.startsWith('mailto:support@echoton.example?subject=')).toBe(true);
    expect(decodeURIComponent(mail)).toContain('Fehlermeldung: Status weicht ab');

    http.expectOne('/api/runs/latest').flush([]);
  });

  it('shows the error class abort in the run view', async () => {
    const fixture = createApp();
    http.expectOne('/api/scenarios').flush(scenarios);
    http.expectOne('/api/runs/latest').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    (dom.querySelector('button.start') as HTMLButtonElement).click();
    http.expectOne('/api/runs').flush({
      id: 'neu', scenarioId: 'a', packageVersion: '1', name: null, status: 'waiting', errorClass: null,
      errorMessage: null, createdAt: '2026-12-01T09:00:00Z', startedAt: null, finishedAt: null,
    });
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    FakeEventSource.instances[0].emit('status', { status: 'failed', errorClass: 'abort', errorMessage: 'Vom Nutzer abgebrochen' });
    fixture.detectChanges();

    expect(dom.querySelector('.error-class')?.textContent).toContain('Abbruch');
    http.expectOne('/api/config').flush({ supportEmail: null });
    http.expectOne('/api/runs/latest').flush([]);
  });

  it('offers no report for a passed run', async () => {
    const fixture = createApp();
    http.expectOne('/api/scenarios').flush(scenarios);
    http.expectOne('/api/runs/latest').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    (dom.querySelector('button.start') as HTMLButtonElement).click();
    http
      .expectOne('/api/runs')
      .flush({ id: 'neu', scenarioId: 'a', packageVersion: '1', name: null, status: 'waiting', errorClass: null,
        errorMessage: null, createdAt: '2026-12-01T09:00:00Z', startedAt: null, finishedAt: null });
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    FakeEventSource.instances[0].emit('status', { status: 'passed' });
    fixture.detectChanges();

    expect(dom.querySelector('.report')).toBeNull();
    http.expectOne('/api/runs/latest').flush([]);
  });

  it('offers data mode only for scenarios that support it and starts with it', async () => {
    const fixture = await loaded();
    const dom = fixture.nativeElement as HTMLElement;

    const dataButtons = Array.from(dom.querySelectorAll('button.data-start')) as HTMLButtonElement[];
    expect(dataButtons).toHaveLength(1);
    expect(dataButtons[0].getAttribute('aria-label')).toBe('Szenario im Daten-Modus starten: Antrag anlegen');
    dataButtons[0].click();
    const start = http.expectOne('/api/runs');
    expect(start.request.body).toEqual({ scenarioId: 'a', dataMode: true });
    start.flush({ ...run('daten', 'a', 'waiting'), dataMode: true });
    http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const source = FakeEventSource.instances[0];
    source.emit('result', { kind: 'id', name: 'Antrag', value: '4711' });
    source.emit('result', { kind: 'login', name: 'Antragsteller', value: 'a.muster' });
    source.emit('result', { kind: 'link', name: 'Antrag öffnen', value: 'https://app.example/antraege/4711' });
    source.emit('result', { kind: 'link', name: 'Unsicher', value: 'javascript:alert(1)' });
    fixture.detectChanges();

    const rows = Array.from(dom.querySelectorAll('.results li'));
    expect(rows.map((z) => z.textContent?.replace(/\s+/g, ' ').trim())).toEqual([
      'Antrag: 4711',
      'Antragsteller: a.muster',
      'Antrag öffnen: https://app.example/antraege/4711',
      'Unsicher: javascript:alert(1)',
    ]);
    const links = Array.from(dom.querySelectorAll('.results a')) as HTMLAnchorElement[];
    expect(links.map((a) => a.getAttribute('href'))).toEqual(['https://app.example/antraege/4711']);
    expect(links[0].getAttribute('rel')).toContain('noopener');
  });

  it('reports a failed start', async () => {
    const fixture = createApp();
    http.expectOne('/api/scenarios').flush(scenarios);
    http.expectOne('/api/runs/latest').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    (dom.querySelector('button.start') as HTMLButtonElement).click();
    http.expectOne('/api/runs').flush('x', { status: 409, statusText: 'Konflikt' });
    fixture.detectChanges();
    expect(dom.querySelector('[role=alert]')?.textContent).toContain('nicht gestartet');
  });

  const run = (id: string, scenarioId: string, status: string) => ({
    id, scenarioId, packageVersion: '1', name: null, status, errorClass: null, errorMessage: null,
    createdAt: '2026-12-01T09:00:00Z', startedAt: null, finishedAt: null,
  });

  async function loaded() {
    const fixture = createApp();
    http.expectOne('/api/scenarios').flush(scenarios);
    http.expectOne('/api/runs/latest').flush([]);
    await fixture.whenStable();
    await new Promise((r) => setTimeout(r));
    http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
    fixture.detectChanges();
    return fixture;
  }

  it('allows further starts during a run and shows the queue', async () => {
    const fixture = await loaded();
    const dom = fixture.nativeElement as HTMLElement;
    expect(dom.querySelector('.queue .empty')).not.toBeNull();

    (dom.querySelector('button.start') as HTMLButtonElement).click();
    http.expectOne('/api/runs').flush(run('eins', 'a', 'waiting'));
    http.expectOne('/api/runs/queue').flush({ current: run('eins', 'a', 'running'), waiting: [] });
    fixture.detectChanges();

    const buttons = Array.from(dom.querySelectorAll('button.start')) as HTMLButtonElement[];
    expect(buttons.every((b) => !b.disabled)).toBe(true);
    buttons[1].click();
    http.expectOne('/api/runs').flush(run('zwei', 'b', 'waiting'));
    http
      .expectOne('/api/runs/queue')
      .flush({ current: run('eins', 'a', 'running'), waiting: [run('zwei', 'b', 'waiting')] });
    fixture.detectChanges();

    expect(dom.querySelector('.queue .current')?.textContent).toContain('Antrag anlegen');
    const waiting = Array.from(dom.querySelectorAll('.queue .waiting li')).map((l) => l.textContent);
    expect(waiting).toHaveLength(1);
    expect(waiting[0]).toContain('Antrag genehmigen');
  });

  it('aborts a run via button and reloads the queue', async () => {
    const fixture = await loaded();
    const dom = fixture.nativeElement as HTMLElement;
    (dom.querySelector('button.start') as HTMLButtonElement).click();
    http.expectOne('/api/runs').flush(run('eins', 'a', 'waiting'));
    http.expectOne('/api/runs/queue').flush({ current: run('eins', 'a', 'running'), waiting: [] });
    fixture.detectChanges();

    (dom.querySelector('.queue .abort') as HTMLButtonElement).click();
    const abortRequest = http.expectOne('/api/runs/eins/abort');
    expect(abortRequest.request.method).toBe('POST');
    abortRequest.flush(null, { status: 202, statusText: 'Accepted' });
    http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
    http.match('/api/runs/latest').forEach((r) => r.flush([]));
    fixture.detectChanges();

    expect(dom.querySelector('.queue .current')).toBeNull();
    expect(dom.querySelector('.queue .empty')).not.toBeNull();
  });

  it('reports a failed abort', async () => {
    const fixture = await loaded();
    const dom = fixture.nativeElement as HTMLElement;
    (dom.querySelector('button.start') as HTMLButtonElement).click();
    http.expectOne('/api/runs').flush(run('eins', 'a', 'waiting'));
    http.expectOne('/api/runs/queue').flush({ current: run('eins', 'a', 'running'), waiting: [] });
    fixture.detectChanges();

    (dom.querySelector('.queue .abort') as HTMLButtonElement).click();
    http.expectOne('/api/runs/eins/abort').flush('x', { status: 409, statusText: 'Konflikt' });
    http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
    http.match('/api/runs/latest').forEach((r) => r.flush([]));
    fixture.detectChanges();

    expect(dom.querySelector('.queue [role=alert]')?.textContent).toContain('nicht abgebrochen');
  });

  describe('undo', () => {
    const finishedRun = { ...run('alt', 'a', 'failed'), mode: 'run', undoOf: null };
    const runLogOf = (status: string) => [
      { nr: 1, objectType: 'antrag', id: '4711', status, message: null },
      { nr: 2, objectType: 'dokument', id: 'd-1', status: 'reverted', message: null },
    ];

    async function withOpenUndo() {
      const fixture = createApp();
      http.expectOne('/api/scenarios').flush(scenarios);
      http.expectOne('/api/runs/latest').flush([]);
      http.expectOne('/api/runs/open-undo').flush([{ run: finishedRun, open: 1 }]);
      await fixture.whenStable();
      await new Promise((r) => setTimeout(r));
      http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
      fixture.detectChanges();
      return fixture;
    }

    /** Opens the run via the notice and replays its events. */
    function showRun(fixture: ReturnType<typeof createApp>, status = 'open') {
      const dom = fixture.nativeElement as HTMLElement;
      (dom.querySelector('.open-undo .show') as HTMLButtonElement).click();
      fixture.detectChanges();
      const source = FakeEventSource.instances[FakeEventSource.instances.length - 1];
      expect(source.url).toBe('/api/runs/alt/events');
      source.emit('status', { status: 'failed' });
      http.expectOne('/api/runs/alt/run-log').flush(runLogOf(status));
      http.match('/api/runs/latest').forEach((r) => r.flush([]));
      http.match('/api/runs/open-undo').forEach((r) => r.flush([{ run: finishedRun, open: 1 }]));
      http.match('/api/runs/queue').forEach((r) => r.flush({ current: null, waiting: [] }));
      fixture.detectChanges();
      return dom;
    }

    it('shows open undo entries as notice and discards them only after confirmation', async () => {
      const fixture = await withOpenUndo();
      const dom = fixture.nativeElement as HTMLElement;

      expect(dom.querySelector('.open-undo')?.textContent).toContain('Antrag anlegen: 1 Objekt nicht zurückgebaut');
      (dom.querySelector('.open-undo .discard') as HTMLButtonElement).click();
      fixture.detectChanges();
      http.expectNone('/api/runs/alt/undo/discard');
      (dom.querySelector('.open-undo .discard-back') as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.open-undo .discard') as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.open-undo .discard-confirm') as HTMLButtonElement).click();
      http.expectOne('/api/runs/alt/undo/discard').flush({ discarded: 1 });
      http.expectOne('/api/runs/open-undo').flush([]);
      fixture.detectChanges();

      expect(dom.querySelector('.open-undo')).toBeNull();
    });

    it('reports a failed discard', async () => {
      const fixture = await withOpenUndo();
      const dom = fixture.nativeElement as HTMLElement;
      (dom.querySelector('.open-undo .discard') as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.open-undo .discard-confirm') as HTMLButtonElement).click();
      http.expectOne('/api/runs/alt/undo/discard').flush('x', { status: 409, statusText: 'Konflikt' });
      http.expectOne('/api/runs/open-undo').flush([{ run: finishedRun, open: 1 }]);
      fixture.detectChanges();

      expect(dom.querySelector('.open-undo [role=alert]')?.textContent).toContain('nicht verworfen');
    });

    it('starts the undo on the run and shows the result per object', async () => {
      const fixture = await withOpenUndo();
      const dom = showRun(fixture);

      expect(Array.from(dom.querySelectorAll('.objects li')).map((l) => l.textContent?.replace(/\s+/g, ' ').trim())).toEqual([
        'antrag 4711 (offen)',
        'dokument d-1 (zurückgebaut)',
      ]);
      expect(dom.querySelector('.undo-notice')?.textContent).toContain('1 Objekt ist noch nicht zurückgebaut');
      (dom.querySelector('.undo-start') as HTMLButtonElement).click();
      http.expectOne('/api/runs/alt/undo').flush({ ...run('undo-1', 'a', 'waiting'), mode: 'undo', undoOf: 'alt' });
      http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
      fixture.detectChanges();

      const source = FakeEventSource.instances[FakeEventSource.instances.length - 1];
      expect(source.url).toBe('/api/runs/undo-1/events');
      source.emit('undo-result', { nr: 1, objectType: 'antrag', id: '4711', status: 'skipped', message: 'Status weicht ab' });
      fixture.detectChanges();
      expect(dom.querySelector('h4')?.textContent).toBe('Zurückgebaute Objekte');
      expect(dom.querySelector('.objects li .undo-status')?.textContent).toBe('(übersprungen mit Warnung)');
      expect(dom.querySelector('.objects li .undo-message')?.textContent).toBe('– Status weicht ab');
      source.emit('status', { status: 'passed' });
      fixture.detectChanges();
      expect(dom.querySelector('.undo')).toBeNull();
      http.match('/api/runs/latest').forEach((r) => r.flush([]));
      http.match('/api/runs/open-undo').forEach((r) => r.flush([]));
      http.match('/api/runs/queue').forEach((r) => r.flush({ current: null, waiting: [] }));
    });

    it('reports a failed undo start and discards on the run', async () => {
      const fixture = await withOpenUndo();
      const dom = showRun(fixture);

      (dom.querySelector('.undo-start') as HTMLButtonElement).click();
      http.expectOne('/api/runs/alt/undo').flush('x', { status: 409, statusText: 'Konflikt' });
      fixture.detectChanges();
      expect(dom.querySelector('.undo-error')?.textContent).toContain('nicht gestartet');

      (dom.querySelector('.undo .discard') as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.undo .discard-confirm') as HTMLButtonElement).click();
      http.expectOne('/api/runs/alt/undo/discard').flush({ discarded: 1 });
      http.expectOne('/api/runs/alt/run-log').flush(runLogOf('discarded'));
      http.match('/api/runs/open-undo').forEach((r) => r.flush([]));
      fixture.detectChanges();

      expect(dom.querySelector('.undo')).toBeNull();
      expect(dom.querySelector('.objects li')?.textContent).toContain('(verworfen)');
    });

    it('reports a failed discard on the run', async () => {
      const fixture = await withOpenUndo();
      const dom = showRun(fixture);
      (dom.querySelector('.undo .discard') as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.undo .discard-confirm') as HTMLButtonElement).click();
      http.expectOne('/api/runs/alt/undo/discard').flush('x', { status: 409, statusText: 'Konflikt' });
      fixture.detectChanges();
      expect(dom.querySelector('.undo-error')?.textContent).toContain('nicht verworfen');
    });

    it('offers no undo when all objects are resolved', async () => {
      const finishedFixture = await withOpenUndo();
      const dom = showRun(finishedFixture, 'reverted');
      expect(dom.querySelector('.undo-start')).toBeNull();
    });
  });

  describe('reversibility, smoke recommendation and availability', () => {
    const more = [
      { ...scenarios[0], id: 'u', title: 'Unwiderruflich', tags: [], path: ['Technik', 'Unwiderruflich'], reversibility: 'none' },
      { ...scenarios[0], id: 'db', title: 'Mit DB', tags: ['smoke'], path: ['Technik', 'Mit DB'], available: false, unavailableReason: 'Kein Zugang zur Kunden-DB konfiguriert' },
    ];

    async function withMore() {
      const fixture = createApp();
      http.expectOne('/api/scenarios').flush([...scenarios, ...more]);
      http.expectOne('/api/runs/latest').flush([]);
      await fixture.whenStable();
      await new Promise((r) => setTimeout(r));
      http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
      fixture.detectChanges();
      return fixture;
    }

    it('shows the reversibility of each scenario', async () => {
      const dom = (await withMore()).nativeElement as HTMLElement;

      const texts = Array.from(dom.querySelectorAll('.reversibility')).map((e) => e.textContent?.trim());
      expect(texts).toEqual(['vollständig rückbaubar', 'teilweise rückbaubar', 'nicht rückbaubar', 'vollständig rückbaubar']);
    });

    it('recommends available smoke scenarios as first run and starts them', async () => {
      const fixture = await withMore();
      const dom = fixture.nativeElement as HTMLElement;

      const recommendation = dom.querySelector('.smoke-recommendation') as HTMLElement;
      expect(recommendation.textContent).toContain('Empfohlener erster Lauf');
      expect(Array.from(recommendation.querySelectorAll('li')).map((l) => l.textContent?.replace('Starten', '').trim())).toEqual(['Antrag anlegen']);
      expect(dom.querySelector('button.scenario + .reversibility + .smoke')?.textContent).toContain('Smoke-Lauf');
      (recommendation.querySelector('button.smoke-start') as HTMLButtonElement).click();
      expect(http.expectOne('/api/runs').request.body).toEqual({ scenarioId: 'a' });
      http.match('/api/runs/queue');
    });

    it('shows no smoke recommendation when no smoke scenario is available', async () => {
      const fixture = createApp();
      http.expectOne('/api/scenarios').flush([more[1]]);
      http.expectOne('/api/runs/latest').flush([]);
      await fixture.whenStable();
      await new Promise((r) => setTimeout(r));
      http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
      fixture.detectChanges();

      expect((fixture.nativeElement as HTMLElement).querySelector('.smoke-recommendation')).toBeNull();
    });

    it('marks unavailable scenarios and disables their start buttons', async () => {
      const fixture = await withMore();
      const dom = fixture.nativeElement as HTMLElement;

      expect(dom.querySelector('.unavailable')?.textContent).toContain('Kein Zugang zur Kunden-DB konfiguriert');
      const start = Array.from(dom.querySelectorAll('button.start')) as HTMLButtonElement[];
      expect(start.map((b) => b.disabled)).toEqual([false, false, false, true]);
      const dataButtons = Array.from(dom.querySelectorAll('button.data-start')) as HTMLButtonElement[];
      expect(dataButtons.map((b) => b.disabled)).toEqual([false, false, true]);
      (dom.querySelectorAll('button.scenario')[3] as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(dom.querySelector('section[aria-live=polite] .unavailable')?.textContent).toContain('Nicht verfügbar');
    });

    it('requires confirmation before the start when undo is not possible', async () => {
      const fixture = await withMore();
      const dom = fixture.nativeElement as HTMLElement;

      (dom.querySelectorAll('button.start')[2] as HTMLButtonElement).click();
      fixture.detectChanges();
      http.expectNone('/api/runs');
      expect(dom.querySelector('.confirmation')?.textContent).toContain('nicht rückbaubar');

      (dom.querySelector('.confirmation .confirm') as HTMLButtonElement).click();
      const start = http.expectOne('/api/runs');
      expect(start.request.body).toEqual({ scenarioId: 'u', confirmed: true });
      start.flush(run('eins', 'u', 'waiting'));
      http.match('/api/runs/queue');
      fixture.detectChanges();
      expect(dom.querySelector('.confirmation')).toBeNull();
    });

    it('shows the confirmation only for the affected scenario', async () => {
      const fixture = await withMore();
      const dom = fixture.nativeElement as HTMLElement;

      (dom.querySelectorAll('button.start')[2] as HTMLButtonElement).click();
      (dom.querySelectorAll('button.scenario')[0] as HTMLButtonElement).click();
      fixture.detectChanges();

      expect(dom.querySelector('.confirmation')).toBeNull();
    });

    it('does not start when the confirmation is dismissed', async () => {
      const fixture = await withMore();
      const dom = fixture.nativeElement as HTMLElement;

      (dom.querySelectorAll('button.start')[2] as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.confirmation .discard') as HTMLButtonElement).click();
      fixture.detectChanges();

      http.expectNone('/api/runs');
      expect(dom.querySelector('.confirmation')).toBeNull();
    });

    it('ignores a confirmation when nothing is pending', async () => {
      const fixture = await withMore();
      (fixture.componentInstance as unknown as { confirm(): void }).confirm();

      http.expectNone('/api/runs');
    });
  });
});
