import { LaufVerlauf, START_VERLAUF, wendeAn } from './lauf';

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
});
