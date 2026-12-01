import { fromRunLog, isWebLink, RunProgress, mailtoLink, openObjects, reportUrl, INITIAL_PROGRESS, applyEvent } from './run';

describe('applyEvent', () => {
  it('merges a started step into one entry when it ends', () => {
    let v: RunProgress = INITIAL_PROGRESS;
    v = applyEvent(v, { type: 'step', data: { name: 'Antrag anlegen', status: 'started' } });
    expect(v.steps).toEqual([{ name: 'Antrag anlegen', status: 'running', durationMs: undefined }]);
    v = applyEvent(v, { type: 'step', data: { name: 'Antrag anlegen', status: 'ok', durationMs: 12 } });
    expect(v.steps).toEqual([{ name: 'Antrag anlegen', status: 'ok', durationMs: 12 }]);
  });

  it('takes over status, error class and message', () => {
    const v = applyEvent(INITIAL_PROGRESS, {
      type: 'status',
      data: { status: 'failed', errorClass: 'assertion', errorMessage: 'Status weicht ab' },
    });
    expect(v).toMatchObject({ status: 'failed', errorClass: 'assertion', errorMessage: 'Status weicht ab' });
  });

  it('collects log lines and ignores unknown types', () => {
    let v = applyEvent(INITIAL_PROGRESS, { type: 'log', data: { text: 'Zeile' } });
    v = applyEvent(v, { type: 'sonstiges', data: {} });
    expect(v.log).toEqual(['Zeile']);
  });

  it('collects the created objects from the run log and ignores repetitions', () => {
    let v = applyEvent(INITIAL_PROGRESS, { type: 'undo', data: { nr: 1, objectType: 'antrag', id: '4711', handler: 'h', params: {} } });
    v = applyEvent(v, { type: 'undo', data: { nr: 2, objectType: 'dokument', id: 'd-1', handler: 'h', params: {} } });
    v = applyEvent(v, { type: 'undo', data: { nr: 2, objectType: 'dokument', id: 'd-1', handler: 'h', params: {} } });
    expect(v.objects).toEqual([
      { nr: 1, objectType: 'antrag', id: '4711' },
      { nr: 2, objectType: 'dokument', id: 'd-1' },
    ]);
  });

  it('records the result per object from the undo run and replaces an earlier state', () => {
    let v = applyEvent(INITIAL_PROGRESS, {
      type: 'undo-result',
      data: { nr: 2, objectType: 'dokument', id: 'd-1', status: 'skipped', message: 'Status weicht ab' },
    });
    v = applyEvent(v, { type: 'undo-result', data: { nr: 1, objectType: 'antrag', id: '4711', status: 'reverted' } });
    v = applyEvent(v, { type: 'undo-result', data: { nr: 1, objectType: 'antrag', id: '4711', status: 'failed', message: 'kaputt' } });
    expect(v.objects).toEqual([
      { nr: 2, objectType: 'dokument', id: 'd-1', status: 'skipped', message: 'Status weicht ab' },
      { nr: 1, objectType: 'antrag', id: '4711', status: 'failed', message: 'kaputt' },
    ]);
  });

  it('collects the reported results in order', () => {
    let v = applyEvent(INITIAL_PROGRESS, { type: 'result', data: { kind: 'id', name: 'Antrag', value: '4711' } });
    v = applyEvent(v, { type: 'result', data: { kind: 'link', name: 'Öffnen', value: 'https://app.example/4711' } });
    expect(v.results).toEqual([
      { kind: 'id', name: 'Antrag', value: '4711' },
      { kind: 'link', name: 'Öffnen', value: 'https://app.example/4711' },
    ]);
  });
});

describe('run log', () => {
  it('objects without state, open ones and failed ones count as open', () => {
    const objects = fromRunLog([
      { nr: 1, objectType: 'a', id: '1', status: 'open', message: null },
      { nr: 2, objectType: 'a', id: '2', status: 'reverted', message: null },
      { nr: 3, objectType: 'a', id: '3', status: 'failed', message: 'x' },
      { nr: 4, objectType: 'a', id: '4', status: 'skipped', message: 'y' },
      { nr: 5, objectType: 'a', id: '5', status: 'discarded', message: null },
    ]);
    expect(openObjects(objects).map((o) => o.nr)).toEqual([1, 3]);
    expect(openObjects([{ nr: 9, objectType: 'a', id: '9' }]).map((o) => o.nr)).toEqual([9]);
  });
});

describe('isWebLink', () => {
  it('allows only http and https', () => {
    expect(isWebLink('https://app.example')).toBe(true);
    expect(isWebLink('HTTP://app.example')).toBe(true);
    expect(isWebLink('javascript:alert(1)')).toBe(false);
    expect(isWebLink('//app.example')).toBe(false);
  });
});

describe('mailtoLink', () => {
  const data = {
    scenarioId: 'antrag-anlegen',
    runId: 'abc-1',
    packageVersion: '1.2.3',
    errorClass: 'assertion' as const,
    errorMessage: 'Status & Co weicht ab',
  };

  function parts(link: string) {
    const [head, query] = link.split('?');
    const params = new URLSearchParams(query);
    return { head, subject: params.get('subject'), text: params.get('body') };
  }

  it('prefills recipient, subject and body', () => {
    const { head, subject, text } = parts(mailtoLink('support@echoton.example', data));

    expect(head).toBe('mailto:support@echoton.example');
    expect(subject).toBe('Fehlerreport: antrag-anlegen (Lauf abc-1)');
    expect(text).toContain('Szenario: antrag-anlegen');
    expect(text).toContain('Paketversion: 1.2.3');
    expect(text).toContain('Fehlerklasse: Fachlicher Fehler');
    expect(text).toContain('Fehlermeldung: Status & Co weicht ab');
  });

  it('mentions an aborted run in the body', () => {
    const { text } = parts(mailtoLink(null, { ...data, errorClass: 'abort', errorMessage: 'Vom Nutzer abgebrochen' }));

    expect(text).toContain('ein Lauf wurde abgebrochen.');
    expect(text).toContain('Fehlerklasse: Abbruch');
  });

  it('leaves the recipient empty without a support address and truncates long messages', () => {
    const { head, text } = parts(mailtoLink(null, { ...data, errorMessage: 'x'.repeat(2000) }));

    expect(head).toBe('mailto:');
    expect(text).not.toContain('x'.repeat(501));
  });

  it('points to the report endpoint of the run', () => {
    expect(reportUrl('a b')).toBe('/api/runs/a%20b/report');
  });
});
