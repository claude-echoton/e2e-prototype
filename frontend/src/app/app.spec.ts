import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { App } from './app';
import { FakeEventSource, fakeEventSourceBereitstellen } from './testen';

const szenarien = [
  { id: 'a', title: 'Antrag anlegen', path: ['Anträge', 'Erfassung', 'Antrag anlegen'], tags: ['smoke'], text: 'Der Antragsteller legt an.', dataMode: true, reversibility: 'full', available: true, unavailableReason: null, status: 'released', outdated: false },
  { id: 'b', title: 'Antrag genehmigen', path: ['Anträge', 'Bearbeitung', 'Antrag genehmigen'], tags: [], text: 'Der Sachbearbeiter genehmigt.', dataMode: false, reversibility: 'partial', available: true, unavailableReason: null, status: 'released', outdated: false },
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
    http.expectOne('/api/scenarios').flush([]);
    await fixture.whenStable();
    const dom = fixture.nativeElement as HTMLElement;
    expect(dom.querySelector('h1')?.textContent).toContain('Basis für fachliche Tests');
  });

  it('zeigt Bereich, Feature und Szenario als Baum', async () => {
    const fixture = starten();
    http.expectOne('/api/scenarios').flush(szenarien);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    const summaries = Array.from(dom.querySelectorAll('summary')).map((s) => s.textContent?.trim());
    expect(summaries).toEqual(['Anträge', 'Erfassung', 'Bearbeitung']);
    const buttons = Array.from(dom.querySelectorAll('button.szenario')).map((b) => b.textContent?.trim());
    expect(buttons).toEqual(['Antrag anlegen', 'Antrag genehmigen']);
  });

  it('kennzeichnet Entwürfe und veralteten Code', async () => {
    const fixture = starten();
    http.expectOne('/api/scenarios').flush([
      { ...szenarien[0], status: 'draft' },
      { ...szenarien[1], outdated: true },
    ]);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    expect(dom.querySelector('.markierung.draft')?.textContent).toContain('Entwurf');
    expect(dom.querySelectorAll('.markierung.veraltet')).toHaveLength(1);
    expect(dom.querySelector('.markierung.veraltet')?.textContent).toContain('Code veraltet');
  });

  it('zeigt keine Markierung für freigegebenen, aktuellen Code', async () => {
    const fixture = starten();
    http.expectOne('/api/scenarios').flush(szenarien);
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('.markierung')).toBeNull();
  });

  it('warnt vor einem fehlenden Undo-Handler', async () => {
    const fixture = starten();
    http.expectOne('/api/scenarios').flush(szenarien);
    http.expectOne('/api/package').flush({
      name: 'p', version: '1.0.0', runtime: '>=0.1.0', runtimeVersion: '0.1.0',
      warnings: ["Undo-Handler 'undo/alt.ts' fehlt im Paket, 1 offener Eintrag in 1 Lauf lassen sich nicht zurückbauen"],
    });
    await fixture.whenStable();
    fixture.detectChanges();
    const warnung = (fixture.nativeElement as HTMLElement).querySelector('.paket-warnung');
    expect(warnung?.textContent).toContain("Undo-Handler 'undo/alt.ts' fehlt im Paket");
  });

  it('zeigt keine Paketwarnung ohne Hinweise oder bei Fehler des Abrufs', async () => {
    const fixture = starten();
    http.expectOne('/api/scenarios').flush(szenarien);
    http.expectOne('/api/package').flush('kaputt', { status: 500, statusText: 'Fehler' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('.paket-warnung')).toBeNull();
  });

  it('zeigt den Szenariotext als Beschreibung nach Auswahl', async () => {
    const fixture = starten();
    http.expectOne('/api/scenarios').flush(szenarien);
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
    http.expectOne('/api/scenarios').flush('x', { status: 500, statusText: 'Fehler' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('[role=alert]')?.textContent).toContain('nicht geladen');
  });

  it('Smoke: lädt die Liste, startet einen Lauf und zeigt Schritte, Ergebnis und Fehlerklasse', async () => {
    const fixture = starten();
    http.expectOne('/api/scenarios').flush(szenarien);
    http.expectOne('/api/runs/latest').flush([
      {
        id: 'alt', scenarioId: 'b', packageVersion: '1', name: null, status: 'passed', errorClass: null,
        errorMessage: null, createdAt: '2026-12-01T08:30:00Z', startedAt: null, finishedAt: null,
      },
    ]);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;

    const infos = Array.from(dom.querySelectorAll('.lauf-info')).map((i) => i.textContent?.trim());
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

    const quelle = FakeEventSource.alle[0];
    expect(quelle.url).toBe('/api/runs/neu/events');
    quelle.senden('status', { status: 'running' });
    quelle.senden('step', { name: 'Antrag anlegen', status: 'started' });
    fixture.detectChanges();
    expect(dom.querySelector('.lauf-status')?.textContent).toBe('läuft');
    expect(dom.querySelector('.schritte li')?.textContent).toContain('läuft');

    quelle.senden('undo', { nr: 1, objectType: 'antrag', id: '4711', handler: 'undo/antrag.ts', params: {} });
    fixture.detectChanges();
    expect(dom.querySelector('.objekte li')?.textContent?.trim()).toBe('antrag 4711');

    quelle.senden('step', { name: 'Antrag anlegen', status: 'error', durationMs: 3 });
    quelle.senden('status', { status: 'failed', errorClass: 'assertion', errorMessage: 'Status weicht ab' });
    fixture.detectChanges();
    expect(dom.querySelector('.schritte li')?.textContent).toContain('Fehler');
    expect(dom.querySelector('.fehlerklasse')?.textContent).toContain('Fachlicher Fehler');
    expect(dom.querySelector('.fehlermeldung')?.textContent).toBe('Status weicht ab');
    expect(quelle.geschlossen).toBe(true);

    http.expectOne('/api/config').flush({ supportEmail: 'support@echoton.example' });
    fixture.detectChanges();
    expect(dom.querySelector('.report-hinweis')?.textContent).toContain('Session-Cookies und Tokens');
    expect(dom.querySelector('.report-hinweis')?.textContent).toContain('fachliche Daten');
    const download = dom.querySelector('a.report-download') as HTMLAnchorElement;
    expect(download.getAttribute('href')).toBe('/api/runs/neu/report');
    expect(download.hasAttribute('download')).toBe(true);
    const mail = (dom.querySelector('a.report-mail') as HTMLAnchorElement).getAttribute('href') ?? '';
    expect(mail.startsWith('mailto:support@echoton.example?subject=')).toBe(true);
    expect(decodeURIComponent(mail)).toContain('Fehlermeldung: Status weicht ab');

    http.expectOne('/api/runs/latest').flush([]);
  });

  it('zeigt die Fehlerklasse Abbruch in der Laufansicht', async () => {
    const fixture = starten();
    http.expectOne('/api/scenarios').flush(szenarien);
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

    FakeEventSource.alle[0].senden('status', { status: 'failed', errorClass: 'abort', errorMessage: 'Vom Nutzer abgebrochen' });
    fixture.detectChanges();

    expect(dom.querySelector('.fehlerklasse')?.textContent).toContain('Abbruch');
    http.expectOne('/api/config').flush({ supportEmail: null });
    http.expectOne('/api/runs/latest').flush([]);
  });

  it('bietet bei einem bestandenen Lauf keinen Report an', async () => {
    const fixture = starten();
    http.expectOne('/api/scenarios').flush(szenarien);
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

    FakeEventSource.alle[0].senden('status', { status: 'passed' });
    fixture.detectChanges();

    expect(dom.querySelector('.report')).toBeNull();
    http.expectOne('/api/runs/latest').flush([]);
  });

  it('bietet den Daten-Modus nur bei Szenarien mit Unterstützung an und startet damit', async () => {
    const fixture = await geladen();
    const dom = fixture.nativeElement as HTMLElement;

    const daten = Array.from(dom.querySelectorAll('button.daten-start')) as HTMLButtonElement[];
    expect(daten).toHaveLength(1);
    expect(daten[0].getAttribute('aria-label')).toBe('Szenario im Daten-Modus starten: Antrag anlegen');
    daten[0].click();
    const start = http.expectOne('/api/runs');
    expect(start.request.body).toEqual({ scenarioId: 'a', dataMode: true });
    start.flush({ ...lauf('daten', 'a', 'waiting'), dataMode: true });
    http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const quelle = FakeEventSource.alle[0];
    quelle.senden('result', { kind: 'id', name: 'Antrag', value: '4711' });
    quelle.senden('result', { kind: 'login', name: 'Antragsteller', value: 'a.muster' });
    quelle.senden('result', { kind: 'link', name: 'Antrag öffnen', value: 'https://app.example/antraege/4711' });
    quelle.senden('result', { kind: 'link', name: 'Unsicher', value: 'javascript:alert(1)' });
    fixture.detectChanges();

    const zeilen = Array.from(dom.querySelectorAll('.ergebnisse li'));
    expect(zeilen.map((z) => z.textContent?.replace(/\s+/g, ' ').trim())).toEqual([
      'Antrag: 4711',
      'Antragsteller: a.muster',
      'Antrag öffnen: https://app.example/antraege/4711',
      'Unsicher: javascript:alert(1)',
    ]);
    const links = Array.from(dom.querySelectorAll('.ergebnisse a')) as HTMLAnchorElement[];
    expect(links.map((a) => a.getAttribute('href'))).toEqual(['https://app.example/antraege/4711']);
    expect(links[0].getAttribute('rel')).toContain('noopener');
  });

  it('meldet einen fehlgeschlagenen Start', async () => {
    const fixture = starten();
    http.expectOne('/api/scenarios').flush(szenarien);
    http.expectOne('/api/runs/latest').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    (dom.querySelector('button.start') as HTMLButtonElement).click();
    http.expectOne('/api/runs').flush('x', { status: 409, statusText: 'Konflikt' });
    fixture.detectChanges();
    expect(dom.querySelector('[role=alert]')?.textContent).toContain('nicht gestartet');
  });

  const lauf = (id: string, scenarioId: string, status: string) => ({
    id, scenarioId, packageVersion: '1', name: null, status, errorClass: null, errorMessage: null,
    createdAt: '2026-12-01T09:00:00Z', startedAt: null, finishedAt: null,
  });

  async function geladen() {
    const fixture = starten();
    http.expectOne('/api/scenarios').flush(szenarien);
    http.expectOne('/api/runs/latest').flush([]);
    await fixture.whenStable();
    await new Promise((r) => setTimeout(r));
    http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
    fixture.detectChanges();
    return fixture;
  }

  it('lässt weitere Starts während eines Laufs zu und zeigt die Warteschlange', async () => {
    const fixture = await geladen();
    const dom = fixture.nativeElement as HTMLElement;
    expect(dom.querySelector('.warteschlange .leer')).not.toBeNull();

    (dom.querySelector('button.start') as HTMLButtonElement).click();
    http.expectOne('/api/runs').flush(lauf('eins', 'a', 'waiting'));
    http.expectOne('/api/runs/queue').flush({ current: lauf('eins', 'a', 'running'), waiting: [] });
    fixture.detectChanges();

    const buttons = Array.from(dom.querySelectorAll('button.start')) as HTMLButtonElement[];
    expect(buttons.every((b) => !b.disabled)).toBe(true);
    buttons[1].click();
    http.expectOne('/api/runs').flush(lauf('zwei', 'b', 'waiting'));
    http
      .expectOne('/api/runs/queue')
      .flush({ current: lauf('eins', 'a', 'running'), waiting: [lauf('zwei', 'b', 'waiting')] });
    fixture.detectChanges();

    expect(dom.querySelector('.warteschlange .aktuell')?.textContent).toContain('Antrag anlegen');
    const wartend = Array.from(dom.querySelectorAll('.warteschlange .wartend li')).map((l) => l.textContent);
    expect(wartend).toHaveLength(1);
    expect(wartend[0]).toContain('Antrag genehmigen');
  });

  it('bricht einen Lauf per Button ab und lädt die Warteschlange neu', async () => {
    const fixture = await geladen();
    const dom = fixture.nativeElement as HTMLElement;
    (dom.querySelector('button.start') as HTMLButtonElement).click();
    http.expectOne('/api/runs').flush(lauf('eins', 'a', 'waiting'));
    http.expectOne('/api/runs/queue').flush({ current: lauf('eins', 'a', 'running'), waiting: [] });
    fixture.detectChanges();

    (dom.querySelector('.warteschlange .abbrechen') as HTMLButtonElement).click();
    const abbruch = http.expectOne('/api/runs/eins/abort');
    expect(abbruch.request.method).toBe('POST');
    abbruch.flush(null, { status: 202, statusText: 'Accepted' });
    http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
    http.match('/api/runs/latest').forEach((r) => r.flush([]));
    fixture.detectChanges();

    expect(dom.querySelector('.warteschlange .aktuell')).toBeNull();
    expect(dom.querySelector('.warteschlange .leer')).not.toBeNull();
  });

  it('meldet einen fehlgeschlagenen Abbruch', async () => {
    const fixture = await geladen();
    const dom = fixture.nativeElement as HTMLElement;
    (dom.querySelector('button.start') as HTMLButtonElement).click();
    http.expectOne('/api/runs').flush(lauf('eins', 'a', 'waiting'));
    http.expectOne('/api/runs/queue').flush({ current: lauf('eins', 'a', 'running'), waiting: [] });
    fixture.detectChanges();

    (dom.querySelector('.warteschlange .abbrechen') as HTMLButtonElement).click();
    http.expectOne('/api/runs/eins/abort').flush('x', { status: 409, statusText: 'Konflikt' });
    http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
    http.match('/api/runs/latest').forEach((r) => r.flush([]));
    fixture.detectChanges();

    expect(dom.querySelector('.warteschlange [role=alert]')?.textContent).toContain('nicht abgebrochen');
  });

  describe('Undo', () => {
    const beendet = { ...lauf('alt', 'a', 'failed'), mode: 'run', undoOf: null };
    const protokoll = (status: string) => [
      { nr: 1, objectType: 'antrag', id: '4711', status, message: null },
      { nr: 2, objectType: 'dokument', id: 'd-1', status: 'reverted', message: null },
    ];

    async function mitOffenemUndo() {
      const fixture = starten();
      http.expectOne('/api/scenarios').flush(szenarien);
      http.expectOne('/api/runs/latest').flush([]);
      http.expectOne('/api/runs/open-undo').flush([{ run: beendet, open: 1 }]);
      await fixture.whenStable();
      await new Promise((r) => setTimeout(r));
      http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
      fixture.detectChanges();
      return fixture;
    }

    /** Öffnet den Lauf über den Hinweis und spielt dessen Ereignisse ab. */
    function anzeigen(fixture: ReturnType<typeof starten>, status = 'open') {
      const dom = fixture.nativeElement as HTMLElement;
      (dom.querySelector('.offene-undo .anzeigen') as HTMLButtonElement).click();
      fixture.detectChanges();
      const quelle = FakeEventSource.alle[FakeEventSource.alle.length - 1];
      expect(quelle.url).toBe('/api/runs/alt/events');
      quelle.senden('status', { status: 'failed' });
      http.expectOne('/api/runs/alt/run-log').flush(protokoll(status));
      http.match('/api/runs/latest').forEach((r) => r.flush([]));
      http.match('/api/runs/open-undo').forEach((r) => r.flush([{ run: beendet, open: 1 }]));
      http.match('/api/runs/queue').forEach((r) => r.flush({ current: null, waiting: [] }));
      fixture.detectChanges();
      return dom;
    }

    it('zeigt offene Undo-Einträge als Hinweis und verwirft sie erst nach Bestätigung', async () => {
      const fixture = await mitOffenemUndo();
      const dom = fixture.nativeElement as HTMLElement;

      expect(dom.querySelector('.offene-undo')?.textContent).toContain('Antrag anlegen: 1 Objekt nicht zurückgebaut');
      (dom.querySelector('.offene-undo .verwerfen') as HTMLButtonElement).click();
      fixture.detectChanges();
      http.expectNone('/api/runs/alt/undo/discard');
      (dom.querySelector('.offene-undo .verwerfen-zurueck') as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.offene-undo .verwerfen') as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.offene-undo .verwerfen-bestaetigen') as HTMLButtonElement).click();
      http.expectOne('/api/runs/alt/undo/discard').flush({ discarded: 1 });
      http.expectOne('/api/runs/open-undo').flush([]);
      fixture.detectChanges();

      expect(dom.querySelector('.offene-undo')).toBeNull();
    });

    it('meldet ein fehlgeschlagenes Verwerfen', async () => {
      const fixture = await mitOffenemUndo();
      const dom = fixture.nativeElement as HTMLElement;
      (dom.querySelector('.offene-undo .verwerfen') as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.offene-undo .verwerfen-bestaetigen') as HTMLButtonElement).click();
      http.expectOne('/api/runs/alt/undo/discard').flush('x', { status: 409, statusText: 'Konflikt' });
      http.expectOne('/api/runs/open-undo').flush([{ run: beendet, open: 1 }]);
      fixture.detectChanges();

      expect(dom.querySelector('.offene-undo [role=alert]')?.textContent).toContain('nicht verworfen');
    });

    it('startet den Undo am Lauf und zeigt das Ergebnis je Objekt', async () => {
      const fixture = await mitOffenemUndo();
      const dom = anzeigen(fixture);

      expect(Array.from(dom.querySelectorAll('.objekte li')).map((l) => l.textContent?.replace(/\s+/g, ' ').trim())).toEqual([
        'antrag 4711 (offen)',
        'dokument d-1 (zurückgebaut)',
      ]);
      expect(dom.querySelector('.undo-hinweis')?.textContent).toContain('1 Objekt ist noch nicht zurückgebaut');
      (dom.querySelector('.undo-starten') as HTMLButtonElement).click();
      http.expectOne('/api/runs/alt/undo').flush({ ...lauf('undo-1', 'a', 'waiting'), mode: 'undo', undoOf: 'alt' });
      http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
      fixture.detectChanges();

      const quelle = FakeEventSource.alle[FakeEventSource.alle.length - 1];
      expect(quelle.url).toBe('/api/runs/undo-1/events');
      quelle.senden('undo-result', { nr: 1, objectType: 'antrag', id: '4711', status: 'skipped', message: 'Status weicht ab' });
      fixture.detectChanges();
      expect(dom.querySelector('h4')?.textContent).toBe('Zurückgebaute Objekte');
      expect(dom.querySelector('.objekte li .undo-status')?.textContent).toBe('(übersprungen mit Warnung)');
      expect(dom.querySelector('.objekte li .undo-meldung')?.textContent).toBe('– Status weicht ab');
      quelle.senden('status', { status: 'passed' });
      fixture.detectChanges();
      expect(dom.querySelector('.undo')).toBeNull();
      http.match('/api/runs/latest').forEach((r) => r.flush([]));
      http.match('/api/runs/open-undo').forEach((r) => r.flush([]));
      http.match('/api/runs/queue').forEach((r) => r.flush({ current: null, waiting: [] }));
    });

    it('meldet einen fehlgeschlagenen Undo-Start und verwirft am Lauf', async () => {
      const fixture = await mitOffenemUndo();
      const dom = anzeigen(fixture);

      (dom.querySelector('.undo-starten') as HTMLButtonElement).click();
      http.expectOne('/api/runs/alt/undo').flush('x', { status: 409, statusText: 'Konflikt' });
      fixture.detectChanges();
      expect(dom.querySelector('.undo-fehler')?.textContent).toContain('nicht gestartet');

      (dom.querySelector('.undo .verwerfen') as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.undo .verwerfen-bestaetigen') as HTMLButtonElement).click();
      http.expectOne('/api/runs/alt/undo/discard').flush({ discarded: 1 });
      http.expectOne('/api/runs/alt/run-log').flush(protokoll('discarded'));
      http.match('/api/runs/open-undo').forEach((r) => r.flush([]));
      fixture.detectChanges();

      expect(dom.querySelector('.undo')).toBeNull();
      expect(dom.querySelector('.objekte li')?.textContent).toContain('(verworfen)');
    });

    it('meldet ein fehlgeschlagenes Verwerfen am Lauf', async () => {
      const fixture = await mitOffenemUndo();
      const dom = anzeigen(fixture);
      (dom.querySelector('.undo .verwerfen') as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.undo .verwerfen-bestaetigen') as HTMLButtonElement).click();
      http.expectOne('/api/runs/alt/undo/discard').flush('x', { status: 409, statusText: 'Konflikt' });
      fixture.detectChanges();
      expect(dom.querySelector('.undo-fehler')?.textContent).toContain('nicht verworfen');
    });

    it('bietet keinen Undo, wenn alle Objekte erledigt sind', async () => {
      const fertig = await mitOffenemUndo();
      const dom2 = anzeigen(fertig, 'reverted');
      expect(dom2.querySelector('.undo-starten')).toBeNull();
    });
  });

  describe('Reversibilität, Smoke-Empfehlung und Verfügbarkeit', () => {
    const weitere = [
      { ...szenarien[0], id: 'u', title: 'Unwiderruflich', tags: [], path: ['Technik', 'Unwiderruflich'], reversibility: 'none' },
      { ...szenarien[0], id: 'db', title: 'Mit DB', tags: ['smoke'], path: ['Technik', 'Mit DB'], available: false, unavailableReason: 'Kein Zugang zur Kunden-DB konfiguriert' },
    ];

    async function mitWeiteren() {
      const fixture = starten();
      http.expectOne('/api/scenarios').flush([...szenarien, ...weitere]);
      http.expectOne('/api/runs/latest').flush([]);
      await fixture.whenStable();
      await new Promise((r) => setTimeout(r));
      http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
      fixture.detectChanges();
      return fixture;
    }

    it('zeigt die Reversibilität jedes Szenarios', async () => {
      const dom = (await mitWeiteren()).nativeElement as HTMLElement;

      const texte = Array.from(dom.querySelectorAll('.reversibilitaet')).map((e) => e.textContent?.trim());
      expect(texte).toEqual(['vollständig rückbaubar', 'teilweise rückbaubar', 'nicht rückbaubar', 'vollständig rückbaubar']);
    });

    it('empfiehlt verfügbare Smoke-Szenarien als ersten Lauf und startet sie', async () => {
      const fixture = await mitWeiteren();
      const dom = fixture.nativeElement as HTMLElement;

      const empfehlung = dom.querySelector('.smoke-empfehlung') as HTMLElement;
      expect(empfehlung.textContent).toContain('Empfohlener erster Lauf');
      expect(Array.from(empfehlung.querySelectorAll('li')).map((l) => l.textContent?.replace('Starten', '').trim())).toEqual(['Antrag anlegen']);
      expect(dom.querySelector('button.szenario + .reversibilitaet + .smoke')?.textContent).toContain('Smoke-Lauf');
      (empfehlung.querySelector('button.smoke-start') as HTMLButtonElement).click();
      expect(http.expectOne('/api/runs').request.body).toEqual({ scenarioId: 'a' });
      http.match('/api/runs/queue');
    });

    it('zeigt keine Smoke-Empfehlung, wenn kein Smoke-Szenario verfügbar ist', async () => {
      const fixture = starten();
      http.expectOne('/api/scenarios').flush([weitere[1]]);
      http.expectOne('/api/runs/latest').flush([]);
      await fixture.whenStable();
      await new Promise((r) => setTimeout(r));
      http.expectOne('/api/runs/queue').flush({ current: null, waiting: [] });
      fixture.detectChanges();

      expect((fixture.nativeElement as HTMLElement).querySelector('.smoke-empfehlung')).toBeNull();
    });

    it('markiert nicht verfügbare Szenarien und sperrt ihre Start-Buttons', async () => {
      const fixture = await mitWeiteren();
      const dom = fixture.nativeElement as HTMLElement;

      expect(dom.querySelector('.nicht-verfuegbar')?.textContent).toContain('Kein Zugang zur Kunden-DB konfiguriert');
      const start = Array.from(dom.querySelectorAll('button.start')) as HTMLButtonElement[];
      expect(start.map((b) => b.disabled)).toEqual([false, false, false, true]);
      const daten = Array.from(dom.querySelectorAll('button.daten-start')) as HTMLButtonElement[];
      expect(daten.map((b) => b.disabled)).toEqual([false, false, true]);
      (dom.querySelectorAll('button.szenario')[3] as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(dom.querySelector('section[aria-live=polite] .nicht-verfuegbar')?.textContent).toContain('Nicht verfügbar');
    });

    it('verlangt bei nicht möglichem Undo eine Bestätigung vor dem Start', async () => {
      const fixture = await mitWeiteren();
      const dom = fixture.nativeElement as HTMLElement;

      (dom.querySelectorAll('button.start')[2] as HTMLButtonElement).click();
      fixture.detectChanges();
      http.expectNone('/api/runs');
      expect(dom.querySelector('.bestaetigung')?.textContent).toContain('nicht rückbaubar');

      (dom.querySelector('.bestaetigung .bestaetigen') as HTMLButtonElement).click();
      const start = http.expectOne('/api/runs');
      expect(start.request.body).toEqual({ scenarioId: 'u', confirmed: true });
      start.flush(lauf('eins', 'u', 'waiting'));
      http.match('/api/runs/queue');
      fixture.detectChanges();
      expect(dom.querySelector('.bestaetigung')).toBeNull();
    });

    it('zeigt die Bestätigung nur beim betroffenen Szenario', async () => {
      const fixture = await mitWeiteren();
      const dom = fixture.nativeElement as HTMLElement;

      (dom.querySelectorAll('button.start')[2] as HTMLButtonElement).click();
      (dom.querySelectorAll('button.szenario')[0] as HTMLButtonElement).click();
      fixture.detectChanges();

      expect(dom.querySelector('.bestaetigung')).toBeNull();
    });

    it('startet nicht, wenn die Bestätigung verworfen wird', async () => {
      const fixture = await mitWeiteren();
      const dom = fixture.nativeElement as HTMLElement;

      (dom.querySelectorAll('button.start')[2] as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.bestaetigung .verwerfen') as HTMLButtonElement).click();
      fixture.detectChanges();

      http.expectNone('/api/runs');
      expect(dom.querySelector('.bestaetigung')).toBeNull();
    });

    it('ignoriert eine Bestätigung, wenn nichts offen ist', async () => {
      const fixture = await mitWeiteren();
      (fixture.componentInstance as unknown as { bestaetigen(): void }).bestaetigen();

      http.expectNone('/api/runs');
    });
  });
});
