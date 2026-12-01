import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { App } from './app';
import { FakeEventSource, fakeEventSourceBereitstellen } from './testen';

const szenarien = [
  { id: 'a', titel: 'Antrag anlegen', pfad: ['Anträge', 'Erfassung', 'Antrag anlegen'], tags: ['smoke'], text: 'Der Antragsteller legt an.', datenModus: true, reversibilitaet: 'vollstaendig', verfuegbar: true, nichtVerfuegbarGrund: null, status: 'released', veraltet: false },
  { id: 'b', titel: 'Antrag genehmigen', pfad: ['Anträge', 'Bearbeitung', 'Antrag genehmigen'], tags: [], text: 'Der Sachbearbeiter genehmigt.', datenModus: false, reversibilitaet: 'teilweise', verfuegbar: true, nichtVerfuegbarGrund: null, status: 'released', veraltet: false },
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

  it('kennzeichnet Entwürfe und veralteten Code', async () => {
    const fixture = starten();
    http.expectOne('/api/szenarien').flush([
      { ...szenarien[0], status: 'draft' },
      { ...szenarien[1], veraltet: true },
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
    http.expectOne('/api/szenarien').flush(szenarien);
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('.markierung')).toBeNull();
  });

  it('warnt vor einem fehlenden Undo-Handler', async () => {
    const fixture = starten();
    http.expectOne('/api/szenarien').flush(szenarien);
    http.expectOne('/api/paket').flush({
      name: 'p', version: '1.0.0', runtime: '>=0.1.0', runtimeVersion: '0.1.0',
      warnungen: ["Undo-Handler 'undo/alt.ts' fehlt im Paket, 1 offener Eintrag in 1 Lauf lassen sich nicht zurückbauen"],
    });
    await fixture.whenStable();
    fixture.detectChanges();
    const warnung = (fixture.nativeElement as HTMLElement).querySelector('.paket-warnung');
    expect(warnung?.textContent).toContain("Undo-Handler 'undo/alt.ts' fehlt im Paket");
  });

  it('zeigt keine Paketwarnung ohne Hinweise oder bei Fehler des Abrufs', async () => {
    const fixture = starten();
    http.expectOne('/api/szenarien').flush(szenarien);
    http.expectOne('/api/paket').flush('kaputt', { status: 500, statusText: 'Fehler' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('.paket-warnung')).toBeNull();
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
    expect(dom.querySelector('.objekte li')?.textContent?.trim()).toBe('antrag 4711');

    quelle.senden('schritt', { name: 'Antrag anlegen', status: 'fehler', dauerMs: 3 });
    quelle.senden('status', { status: 'fehlgeschlagen', fehlerklasse: 'assertion', fehlermeldung: 'Status weicht ab' });
    fixture.detectChanges();
    expect(dom.querySelector('.schritte li')?.textContent).toContain('Fehler');
    expect(dom.querySelector('.fehlerklasse')?.textContent).toContain('Fachlicher Fehler');
    expect(dom.querySelector('.fehlermeldung')?.textContent).toBe('Status weicht ab');
    expect(quelle.geschlossen).toBe(true);

    http.expectOne('/api/konfiguration').flush({ supportEmail: 'support@echoton.example' });
    fixture.detectChanges();
    expect(dom.querySelector('.report-hinweis')?.textContent).toContain('Session-Cookies und Tokens');
    expect(dom.querySelector('.report-hinweis')?.textContent).toContain('fachliche Daten');
    const download = dom.querySelector('a.report-download') as HTMLAnchorElement;
    expect(download.getAttribute('href')).toBe('/api/laeufe/neu/report');
    expect(download.hasAttribute('download')).toBe(true);
    const mail = (dom.querySelector('a.report-mail') as HTMLAnchorElement).getAttribute('href') ?? '';
    expect(mail.startsWith('mailto:support@echoton.example?subject=')).toBe(true);
    expect(decodeURIComponent(mail)).toContain('Fehlermeldung: Status weicht ab');

    http.expectOne('/api/laeufe/letzte').flush([]);
  });

  it('zeigt die Fehlerklasse Abbruch in der Laufansicht', async () => {
    const fixture = starten();
    http.expectOne('/api/szenarien').flush(szenarien);
    http.expectOne('/api/laeufe/letzte').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    const dom = fixture.nativeElement as HTMLElement;
    (dom.querySelector('button.start') as HTMLButtonElement).click();
    http.expectOne('/api/laeufe').flush({
      id: 'neu', szenarioId: 'a', paketVersion: '1', name: null, status: 'wartend', fehlerklasse: null,
      fehlermeldung: null, angelegtAm: '2026-12-01T09:00:00Z', gestartetAm: null, beendetAm: null,
    });
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    FakeEventSource.alle[0].senden('status', { status: 'fehlgeschlagen', fehlerklasse: 'abbruch', fehlermeldung: 'Vom Nutzer abgebrochen' });
    fixture.detectChanges();

    expect(dom.querySelector('.fehlerklasse')?.textContent).toContain('Abbruch');
    http.expectOne('/api/konfiguration').flush({ supportEmail: null });
    http.expectOne('/api/laeufe/letzte').flush([]);
  });

  it('bietet bei einem bestandenen Lauf keinen Report an', async () => {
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

    FakeEventSource.alle[0].senden('status', { status: 'bestanden' });
    fixture.detectChanges();

    expect(dom.querySelector('.report')).toBeNull();
    http.expectOne('/api/laeufe/letzte').flush([]);
  });

  it('bietet den Daten-Modus nur bei Szenarien mit Unterstützung an und startet damit', async () => {
    const fixture = await geladen();
    const dom = fixture.nativeElement as HTMLElement;

    const daten = Array.from(dom.querySelectorAll('button.daten-start')) as HTMLButtonElement[];
    expect(daten).toHaveLength(1);
    expect(daten[0].getAttribute('aria-label')).toBe('Szenario im Daten-Modus starten: Antrag anlegen');
    daten[0].click();
    const start = http.expectOne('/api/laeufe');
    expect(start.request.body).toEqual({ szenarioId: 'a', datenModus: true });
    start.flush({ ...lauf('daten', 'a', 'wartend'), datenModus: true });
    http.expectOne('/api/laeufe/warteschlange').flush({ aktuell: null, wartend: [] });
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const quelle = FakeEventSource.alle[0];
    quelle.senden('ergebnis', { art: 'id', name: 'Antrag', wert: '4711' });
    quelle.senden('ergebnis', { art: 'login', name: 'Antragsteller', wert: 'a.muster' });
    quelle.senden('ergebnis', { art: 'link', name: 'Antrag öffnen', wert: 'https://app.example/antraege/4711' });
    quelle.senden('ergebnis', { art: 'link', name: 'Unsicher', wert: 'javascript:alert(1)' });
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

  const lauf = (id: string, szenarioId: string, status: string) => ({
    id, szenarioId, paketVersion: '1', name: null, status, fehlerklasse: null, fehlermeldung: null,
    angelegtAm: '2026-12-01T09:00:00Z', gestartetAm: null, beendetAm: null,
  });

  async function geladen() {
    const fixture = starten();
    http.expectOne('/api/szenarien').flush(szenarien);
    http.expectOne('/api/laeufe/letzte').flush([]);
    await fixture.whenStable();
    await new Promise((r) => setTimeout(r));
    http.expectOne('/api/laeufe/warteschlange').flush({ aktuell: null, wartend: [] });
    fixture.detectChanges();
    return fixture;
  }

  it('lässt weitere Starts während eines Laufs zu und zeigt die Warteschlange', async () => {
    const fixture = await geladen();
    const dom = fixture.nativeElement as HTMLElement;
    expect(dom.querySelector('.warteschlange .leer')).not.toBeNull();

    (dom.querySelector('button.start') as HTMLButtonElement).click();
    http.expectOne('/api/laeufe').flush(lauf('eins', 'a', 'wartend'));
    http.expectOne('/api/laeufe/warteschlange').flush({ aktuell: lauf('eins', 'a', 'laeuft'), wartend: [] });
    fixture.detectChanges();

    const buttons = Array.from(dom.querySelectorAll('button.start')) as HTMLButtonElement[];
    expect(buttons.every((b) => !b.disabled)).toBe(true);
    buttons[1].click();
    http.expectOne('/api/laeufe').flush(lauf('zwei', 'b', 'wartend'));
    http
      .expectOne('/api/laeufe/warteschlange')
      .flush({ aktuell: lauf('eins', 'a', 'laeuft'), wartend: [lauf('zwei', 'b', 'wartend')] });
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
    http.expectOne('/api/laeufe').flush(lauf('eins', 'a', 'wartend'));
    http.expectOne('/api/laeufe/warteschlange').flush({ aktuell: lauf('eins', 'a', 'laeuft'), wartend: [] });
    fixture.detectChanges();

    (dom.querySelector('.warteschlange .abbrechen') as HTMLButtonElement).click();
    const abbruch = http.expectOne('/api/laeufe/eins/abbruch');
    expect(abbruch.request.method).toBe('POST');
    abbruch.flush(null, { status: 202, statusText: 'Accepted' });
    http.expectOne('/api/laeufe/warteschlange').flush({ aktuell: null, wartend: [] });
    http.match('/api/laeufe/letzte').forEach((r) => r.flush([]));
    fixture.detectChanges();

    expect(dom.querySelector('.warteschlange .aktuell')).toBeNull();
    expect(dom.querySelector('.warteschlange .leer')).not.toBeNull();
  });

  it('meldet einen fehlgeschlagenen Abbruch', async () => {
    const fixture = await geladen();
    const dom = fixture.nativeElement as HTMLElement;
    (dom.querySelector('button.start') as HTMLButtonElement).click();
    http.expectOne('/api/laeufe').flush(lauf('eins', 'a', 'wartend'));
    http.expectOne('/api/laeufe/warteschlange').flush({ aktuell: lauf('eins', 'a', 'laeuft'), wartend: [] });
    fixture.detectChanges();

    (dom.querySelector('.warteschlange .abbrechen') as HTMLButtonElement).click();
    http.expectOne('/api/laeufe/eins/abbruch').flush('x', { status: 409, statusText: 'Konflikt' });
    http.expectOne('/api/laeufe/warteschlange').flush({ aktuell: null, wartend: [] });
    http.match('/api/laeufe/letzte').forEach((r) => r.flush([]));
    fixture.detectChanges();

    expect(dom.querySelector('.warteschlange [role=alert]')?.textContent).toContain('nicht abgebrochen');
  });

  describe('Undo', () => {
    const beendet = { ...lauf('alt', 'a', 'fehlgeschlagen'), modus: 'lauf', undoVon: null };
    const protokoll = (status: string) => [
      { nr: 1, typ: 'antrag', id: '4711', status, meldung: null },
      { nr: 2, typ: 'dokument', id: 'd-1', status: 'zurueckgebaut', meldung: null },
    ];

    async function mitOffenemUndo() {
      const fixture = starten();
      http.expectOne('/api/szenarien').flush(szenarien);
      http.expectOne('/api/laeufe/letzte').flush([]);
      http.expectOne('/api/laeufe/offene-undo').flush([{ lauf: beendet, offen: 1 }]);
      await fixture.whenStable();
      await new Promise((r) => setTimeout(r));
      http.expectOne('/api/laeufe/warteschlange').flush({ aktuell: null, wartend: [] });
      fixture.detectChanges();
      return fixture;
    }

    /** Öffnet den Lauf über den Hinweis und spielt dessen Ereignisse ab. */
    function anzeigen(fixture: ReturnType<typeof starten>, status = 'offen') {
      const dom = fixture.nativeElement as HTMLElement;
      (dom.querySelector('.offene-undo .anzeigen') as HTMLButtonElement).click();
      fixture.detectChanges();
      const quelle = FakeEventSource.alle[FakeEventSource.alle.length - 1];
      expect(quelle.url).toBe('/api/laeufe/alt/ereignisse');
      quelle.senden('status', { status: 'fehlgeschlagen' });
      http.expectOne('/api/laeufe/alt/protokoll').flush(protokoll(status));
      http.match('/api/laeufe/letzte').forEach((r) => r.flush([]));
      http.match('/api/laeufe/offene-undo').forEach((r) => r.flush([{ lauf: beendet, offen: 1 }]));
      http.match('/api/laeufe/warteschlange').forEach((r) => r.flush({ aktuell: null, wartend: [] }));
      fixture.detectChanges();
      return dom;
    }

    it('zeigt offene Undo-Einträge als Hinweis und verwirft sie erst nach Bestätigung', async () => {
      const fixture = await mitOffenemUndo();
      const dom = fixture.nativeElement as HTMLElement;

      expect(dom.querySelector('.offene-undo')?.textContent).toContain('Antrag anlegen: 1 Objekt nicht zurückgebaut');
      (dom.querySelector('.offene-undo .verwerfen') as HTMLButtonElement).click();
      fixture.detectChanges();
      http.expectNone('/api/laeufe/alt/undo/verwerfen');
      (dom.querySelector('.offene-undo .verwerfen-zurueck') as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.offene-undo .verwerfen') as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.offene-undo .verwerfen-bestaetigen') as HTMLButtonElement).click();
      http.expectOne('/api/laeufe/alt/undo/verwerfen').flush({ verworfen: 1 });
      http.expectOne('/api/laeufe/offene-undo').flush([]);
      fixture.detectChanges();

      expect(dom.querySelector('.offene-undo')).toBeNull();
    });

    it('meldet ein fehlgeschlagenes Verwerfen', async () => {
      const fixture = await mitOffenemUndo();
      const dom = fixture.nativeElement as HTMLElement;
      (dom.querySelector('.offene-undo .verwerfen') as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.offene-undo .verwerfen-bestaetigen') as HTMLButtonElement).click();
      http.expectOne('/api/laeufe/alt/undo/verwerfen').flush('x', { status: 409, statusText: 'Konflikt' });
      http.expectOne('/api/laeufe/offene-undo').flush([{ lauf: beendet, offen: 1 }]);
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
      http.expectOne('/api/laeufe/alt/undo').flush({ ...lauf('undo-1', 'a', 'wartend'), modus: 'undo', undoVon: 'alt' });
      http.expectOne('/api/laeufe/warteschlange').flush({ aktuell: null, wartend: [] });
      fixture.detectChanges();

      const quelle = FakeEventSource.alle[FakeEventSource.alle.length - 1];
      expect(quelle.url).toBe('/api/laeufe/undo-1/ereignisse');
      quelle.senden('undo-ergebnis', { nr: 1, objektTyp: 'antrag', id: '4711', status: 'uebersprungen', meldung: 'Status weicht ab' });
      fixture.detectChanges();
      expect(dom.querySelector('h4')?.textContent).toBe('Zurückgebaute Objekte');
      expect(dom.querySelector('.objekte li .undo-status')?.textContent).toBe('(übersprungen mit Warnung)');
      expect(dom.querySelector('.objekte li .undo-meldung')?.textContent).toBe('– Status weicht ab');
      quelle.senden('status', { status: 'bestanden' });
      fixture.detectChanges();
      expect(dom.querySelector('.undo')).toBeNull();
      http.match('/api/laeufe/letzte').forEach((r) => r.flush([]));
      http.match('/api/laeufe/offene-undo').forEach((r) => r.flush([]));
      http.match('/api/laeufe/warteschlange').forEach((r) => r.flush({ aktuell: null, wartend: [] }));
    });

    it('meldet einen fehlgeschlagenen Undo-Start und verwirft am Lauf', async () => {
      const fixture = await mitOffenemUndo();
      const dom = anzeigen(fixture);

      (dom.querySelector('.undo-starten') as HTMLButtonElement).click();
      http.expectOne('/api/laeufe/alt/undo').flush('x', { status: 409, statusText: 'Konflikt' });
      fixture.detectChanges();
      expect(dom.querySelector('.undo-fehler')?.textContent).toContain('nicht gestartet');

      (dom.querySelector('.undo .verwerfen') as HTMLButtonElement).click();
      fixture.detectChanges();
      (dom.querySelector('.undo .verwerfen-bestaetigen') as HTMLButtonElement).click();
      http.expectOne('/api/laeufe/alt/undo/verwerfen').flush({ verworfen: 1 });
      http.expectOne('/api/laeufe/alt/protokoll').flush(protokoll('verworfen'));
      http.match('/api/laeufe/offene-undo').forEach((r) => r.flush([]));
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
      http.expectOne('/api/laeufe/alt/undo/verwerfen').flush('x', { status: 409, statusText: 'Konflikt' });
      fixture.detectChanges();
      expect(dom.querySelector('.undo-fehler')?.textContent).toContain('nicht verworfen');
    });

    it('bietet keinen Undo, wenn alle Objekte erledigt sind', async () => {
      const fertig = await mitOffenemUndo();
      const dom2 = anzeigen(fertig, 'zurueckgebaut');
      expect(dom2.querySelector('.undo-starten')).toBeNull();
    });
  });

  describe('Reversibilität, Smoke-Empfehlung und Verfügbarkeit', () => {
    const weitere = [
      { ...szenarien[0], id: 'u', titel: 'Unwiderruflich', tags: [], pfad: ['Technik', 'Unwiderruflich'], reversibilitaet: 'nicht-moeglich' },
      { ...szenarien[0], id: 'db', titel: 'Mit DB', tags: ['smoke'], pfad: ['Technik', 'Mit DB'], verfuegbar: false, nichtVerfuegbarGrund: 'Kein Zugang zur Kunden-DB konfiguriert' },
    ];

    async function mitWeiteren() {
      const fixture = starten();
      http.expectOne('/api/szenarien').flush([...szenarien, ...weitere]);
      http.expectOne('/api/laeufe/letzte').flush([]);
      await fixture.whenStable();
      await new Promise((r) => setTimeout(r));
      http.expectOne('/api/laeufe/warteschlange').flush({ aktuell: null, wartend: [] });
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
      expect(http.expectOne('/api/laeufe').request.body).toEqual({ szenarioId: 'a' });
      http.match('/api/laeufe/warteschlange');
    });

    it('zeigt keine Smoke-Empfehlung, wenn kein Smoke-Szenario verfügbar ist', async () => {
      const fixture = starten();
      http.expectOne('/api/szenarien').flush([weitere[1]]);
      http.expectOne('/api/laeufe/letzte').flush([]);
      await fixture.whenStable();
      await new Promise((r) => setTimeout(r));
      http.expectOne('/api/laeufe/warteschlange').flush({ aktuell: null, wartend: [] });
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
      http.expectNone('/api/laeufe');
      expect(dom.querySelector('.bestaetigung')?.textContent).toContain('nicht rückbaubar');

      (dom.querySelector('.bestaetigung .bestaetigen') as HTMLButtonElement).click();
      const start = http.expectOne('/api/laeufe');
      expect(start.request.body).toEqual({ szenarioId: 'u', bestaetigt: true });
      start.flush(lauf('eins', 'u', 'wartend'));
      http.match('/api/laeufe/warteschlange');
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

      http.expectNone('/api/laeufe');
      expect(dom.querySelector('.bestaetigung')).toBeNull();
    });

    it('ignoriert eine Bestätigung, wenn nichts offen ist', async () => {
      const fixture = await mitWeiteren();
      (fixture.componentInstance as unknown as { bestaetigen(): void }).bestaetigen();

      http.expectNone('/api/laeufe');
    });
  });
});
