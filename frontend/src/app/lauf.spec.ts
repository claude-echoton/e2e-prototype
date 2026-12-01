import { ausProtokoll, istWebLink, LaufVerlauf, mailtoLink, offeneObjekte, reportUrl, START_VERLAUF, wendeAn } from './lauf';

describe('wendeAn', () => {
  it('führt einen gestarteten Schritt bei seinem Ende zu einem Eintrag zusammen', () => {
    let v: LaufVerlauf = START_VERLAUF;
    v = wendeAn(v, { typ: 'schritt', daten: { name: 'Antrag anlegen', status: 'gestartet' } });
    expect(v.schritte).toEqual([{ name: 'Antrag anlegen', status: 'laeuft', dauerMs: undefined }]);
    v = wendeAn(v, { typ: 'schritt', daten: { name: 'Antrag anlegen', status: 'ok', dauerMs: 12 } });
    expect(v.schritte).toEqual([{ name: 'Antrag anlegen', status: 'ok', dauerMs: 12 }]);
  });

  it('übernimmt Status, Fehlerklasse und Meldung', () => {
    const v = wendeAn(START_VERLAUF, {
      typ: 'status',
      daten: { status: 'fehlgeschlagen', fehlerklasse: 'assertion', fehlermeldung: 'Status weicht ab' },
    });
    expect(v).toMatchObject({ status: 'fehlgeschlagen', fehlerklasse: 'assertion', fehlermeldung: 'Status weicht ab' });
  });

  it('sammelt Log-Zeilen und ignoriert unbekannte Typen', () => {
    let v = wendeAn(START_VERLAUF, { typ: 'log', daten: { text: 'Zeile' } });
    v = wendeAn(v, { typ: 'sonstiges', daten: {} });
    expect(v.log).toEqual(['Zeile']);
  });

  it('sammelt die angelegten Objekte aus dem Protokoll und ignoriert Wiederholungen', () => {
    let v = wendeAn(START_VERLAUF, { typ: 'undo', daten: { nr: 1, objektTyp: 'antrag', id: '4711', handler: 'h', params: {} } });
    v = wendeAn(v, { typ: 'undo', daten: { nr: 2, objektTyp: 'dokument', id: 'd-1', handler: 'h', params: {} } });
    v = wendeAn(v, { typ: 'undo', daten: { nr: 2, objektTyp: 'dokument', id: 'd-1', handler: 'h', params: {} } });
    expect(v.objekte).toEqual([
      { nr: 1, typ: 'antrag', id: '4711' },
      { nr: 2, typ: 'dokument', id: 'd-1' },
    ]);
  });

  it('hält das Ergebnis je Objekt aus dem Undo-Lauf fest und ersetzt einen früheren Stand', () => {
    let v = wendeAn(START_VERLAUF, {
      typ: 'undo-ergebnis',
      daten: { nr: 2, objektTyp: 'dokument', id: 'd-1', status: 'uebersprungen', meldung: 'Status weicht ab' },
    });
    v = wendeAn(v, { typ: 'undo-ergebnis', daten: { nr: 1, objektTyp: 'antrag', id: '4711', status: 'zurueckgebaut' } });
    v = wendeAn(v, { typ: 'undo-ergebnis', daten: { nr: 1, objektTyp: 'antrag', id: '4711', status: 'fehlgeschlagen', meldung: 'kaputt' } });
    expect(v.objekte).toEqual([
      { nr: 2, typ: 'dokument', id: 'd-1', status: 'uebersprungen', meldung: 'Status weicht ab' },
      { nr: 1, typ: 'antrag', id: '4711', status: 'fehlgeschlagen', meldung: 'kaputt' },
    ]);
  });

  it('sammelt die gemeldeten Ergebnisse in Reihenfolge', () => {
    let v = wendeAn(START_VERLAUF, { typ: 'ergebnis', daten: { art: 'id', name: 'Antrag', wert: '4711' } });
    v = wendeAn(v, { typ: 'ergebnis', daten: { art: 'link', name: 'Öffnen', wert: 'https://app.example/4711' } });
    expect(v.ergebnisse).toEqual([
      { art: 'id', name: 'Antrag', wert: '4711' },
      { art: 'link', name: 'Öffnen', wert: 'https://app.example/4711' },
    ]);
  });
});

describe('Protokoll', () => {
  it('offen sind Objekte ohne Stand, offene und fehlgeschlagene', () => {
    const objekte = ausProtokoll([
      { nr: 1, typ: 'a', id: '1', status: 'offen', meldung: null },
      { nr: 2, typ: 'a', id: '2', status: 'zurueckgebaut', meldung: null },
      { nr: 3, typ: 'a', id: '3', status: 'fehlgeschlagen', meldung: 'x' },
      { nr: 4, typ: 'a', id: '4', status: 'uebersprungen', meldung: 'y' },
      { nr: 5, typ: 'a', id: '5', status: 'verworfen', meldung: null },
    ]);
    expect(offeneObjekte(objekte).map((o) => o.nr)).toEqual([1, 3]);
    expect(offeneObjekte([{ nr: 9, typ: 'a', id: '9' }]).map((o) => o.nr)).toEqual([9]);
  });
});

describe('istWebLink', () => {
  it('lässt nur http und https zu', () => {
    expect(istWebLink('https://app.example')).toBe(true);
    expect(istWebLink('HTTP://app.example')).toBe(true);
    expect(istWebLink('javascript:alert(1)')).toBe(false);
    expect(istWebLink('//app.example')).toBe(false);
  });
});

describe('mailtoLink', () => {
  const daten = {
    szenarioId: 'antrag-anlegen',
    laufId: 'abc-1',
    paketVersion: '1.2.3',
    fehlerklasse: 'assertion' as const,
    fehlermeldung: 'Status & Co weicht ab',
  };

  function teile(link: string) {
    const [kopf, abfrage] = link.split('?');
    const params = new URLSearchParams(abfrage);
    return { kopf, betreff: params.get('subject'), text: params.get('body') };
  }

  it('füllt Empfänger, Betreff und Text vor', () => {
    const { kopf, betreff, text } = teile(mailtoLink('support@echoton.example', daten));

    expect(kopf).toBe('mailto:support@echoton.example');
    expect(betreff).toBe('Fehlerreport: antrag-anlegen (Lauf abc-1)');
    expect(text).toContain('Szenario: antrag-anlegen');
    expect(text).toContain('Paketversion: 1.2.3');
    expect(text).toContain('Fehlerklasse: Fachlicher Fehler');
    expect(text).toContain('Fehlermeldung: Status & Co weicht ab');
  });

  it('nennt einen abgebrochenen Lauf im Text', () => {
    const { text } = teile(mailtoLink(null, { ...daten, fehlerklasse: 'abbruch', fehlermeldung: 'Vom Nutzer abgebrochen' }));

    expect(text).toContain('ein Lauf wurde abgebrochen.');
    expect(text).toContain('Fehlerklasse: Abbruch');
  });

  it('lässt den Empfänger ohne Support-Adresse leer und kürzt lange Meldungen', () => {
    const { kopf, text } = teile(mailtoLink(null, { ...daten, fehlermeldung: 'x'.repeat(2000) }));

    expect(kopf).toBe('mailto:');
    expect(text).not.toContain('x'.repeat(501));
  });

  it('verweist auf den Report-Endpunkt des Laufs', () => {
    expect(reportUrl('a b')).toBe('/api/laeufe/a%20b/report');
  });
});
