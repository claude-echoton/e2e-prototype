import { test, expect } from '@playwright/test';
import { createServer } from 'node:http';
import { existsSync, mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { ende, fuehreAus } from './support/lauf.js';
import {
  benoetigtePersonas,
  fuehreUndoAus,
  ladeHandlerAusPaket,
  type UndoAbhaengigkeiten,
  type UndoProtokollEintrag,
} from '../src/undo.js';

const KONFIG = fileURLToPath(new URL('../src/undo.config.ts', import.meta.url));
const PAKET = fileURLToPath(new URL('../fixtures/undo-paket', import.meta.url));

function eintrag(nr: number, handler: string, params: Record<string, unknown> = {}): UndoProtokollEintrag {
  return { nr, typ: 'antrag', id: `A${nr}`, handler, params };
}

interface Gemeldet {
  nr: number;
  status: string;
  meldung?: string;
}

function deps(handler: Record<string, unknown>, gemeldet: Gemeldet[], reihenfolge: string[] = []): UndoAbhaengigkeiten {
  return {
    ladeHandler: async (pfad) => {
      if (!(pfad in handler)) throw new Error(`Handler '${pfad}' nicht ladbar`);
      return handler[pfad];
    },
    kontext: (e) => ({ typ: e.typ, id: e.id, params: e.params, als: () => Promise.reject(new Error('keine Persona')) }),
    melde: async (e, status, meldung) => {
      gemeldet.push({ nr: e.nr, status, ...(meldung ? { meldung } : {}) });
    },
    schritt: async (name, ausfuehren) => {
      reihenfolge.push(name);
      return ausfuehren();
    },
  };
}

test('check läuft vor jedem Gegenschritt, bei abweichendem Zustand wird übersprungen', async () => {
  const aufrufe: string[] = [];
  const handler = {
    ok: {
      check: () => (aufrufe.push('check ok'), true),
      undo: () => void aufrufe.push('undo ok'),
    },
    abweichend: {
      check: () => (aufrufe.push('check abweichend'), { ok: false, hinweis: 'Status ist nicht mehr neu' }),
      undo: () => void aufrufe.push('undo abweichend'),
    },
    ohneHinweis: { check: async () => false, undo: () => void aufrufe.push('undo ohneHinweis') },
  };
  const gemeldet: Gemeldet[] = [];

  const z = await fuehreUndoAus([eintrag(3, 'ok'), eintrag(2, 'abweichend'), eintrag(1, 'ohneHinweis')], deps(handler, gemeldet));

  expect(aufrufe).toEqual(['check ok', 'undo ok', 'check abweichend']);
  expect(gemeldet).toEqual([
    { nr: 3, status: 'zurueckgebaut' },
    { nr: 2, status: 'uebersprungen', meldung: 'Status ist nicht mehr neu' },
    { nr: 1, status: 'uebersprungen', meldung: 'Zustand weicht vom erwarteten ab' },
  ]);
  expect(z).toEqual({ zurueckgebaut: 1, uebersprungen: 2, fehlgeschlagen: [] });
});

test('ein fehlgeschlagener Gegenschritt stoppt die übrigen nicht und wird gemeldet', async () => {
  const handler = {
    kaputt: { check: () => true, undo: () => Promise.reject(new Error('Gegenschritt kaputt\nStack')) },
    pruefungKaputt: {
      check: () => {
        throw new Error('check kaputt');
      },
      undo: () => {},
    },
    ok: { check: () => true, undo: () => {} },
    unvollstaendig: { check: () => true },
  };
  const gemeldet: Gemeldet[] = [];

  const z = await fuehreUndoAus(
    [eintrag(1, 'kaputt'), eintrag(2, 'pruefungKaputt'), eintrag(3, 'unvollstaendig'), eintrag(4, 'fehlt'), eintrag(5, 'ok')],
    deps(handler, gemeldet),
  );

  expect(gemeldet.map((g) => `${g.nr}:${g.status}`)).toEqual(['1:fehlgeschlagen', '2:fehlgeschlagen', '3:fehlgeschlagen', '4:fehlgeschlagen', '5:zurueckgebaut']);
  expect(gemeldet[0].meldung).toBe('Gegenschritt kaputt');
  expect(gemeldet[2].meldung).toContain("nicht beide Funktionen 'check' und 'undo'");
  expect(z.zurueckgebaut).toBe(1);
  expect(z.fehlgeschlagen.map((f) => f.nr)).toEqual([1, 2, 3, 4]);
});

test('kann das Backend das Ergebnis nicht annehmen, bricht der Undo-Lauf ab', async () => {
  const d = deps({ ok: { check: () => true, undo: () => {} } }, []);
  d.melde = () => Promise.reject(new Error('Backend hat den Aufruf abgelehnt (HTTP 400)'));

  await expect(fuehreUndoAus([eintrag(1, 'ok')], d)).rejects.toThrow('HTTP 400');
});

test('benötigte Personas stammen aus params.persona und sind eindeutig', () => {
  expect(
    benoetigtePersonas([
      eintrag(1, 'h', { persona: 'antragsteller' }),
      eintrag(2, 'h', { persona: 'antragsteller' }),
      eintrag(3, 'h', { persona: 'sachbearbeiter' }),
      eintrag(4, 'h', { persona: '' }),
      eintrag(5, 'h', { persona: 5 }),
      eintrag(6, 'h'),
    ]),
  ).toEqual(['antragsteller', 'sachbearbeiter']);
});

test('Handler-Pfade dürfen das Paket nicht verlassen', async () => {
  const lade = ladeHandlerAusPaket(PAKET);

  await expect(lade('../../src/index.ts')).rejects.toThrow('außerhalb des Pakets');
  await expect(lade('/etc/passwd')).rejects.toThrow('außerhalb des Pakets');
  await expect(lade('.')).rejects.toThrow('außerhalb des Pakets');
  await expect(lade('undo/gibt-es-nicht.ts')).rejects.toThrow('nicht ladbar');
});

interface FakeBackend {
  env: Record<string, string>;
  ereignisse: Record<string, unknown>[];
  stop: () => void;
}

async function fakeBackend(): Promise<FakeBackend> {
  const ereignisse: Record<string, unknown>[] = [];
  const server = createServer((req, res) => {
    let body = '';
    req.on('data', (d) => (body += d));
    req.on('end', () => {
      if (req.headers.authorization === 'Bearer undo-token') ereignisse.push(JSON.parse(body));
      res.writeHead(req.headers.authorization === 'Bearer undo-token' ? 204 : 401).end();
    });
  });
  await new Promise<void>((fertig) => server.listen(0, '127.0.0.1', fertig));
  const port = (server.address() as { port: number }).port;
  return {
    ereignisse,
    stop: () => server.close(),
    env: { BASIS_LOOPBACK_URL: `http://127.0.0.1:${port}`, BASIS_LAUF_TOKEN: 'undo-token' },
  };
}

function undoEnv(backend: FakeBackend, eintraege: UndoProtokollEintrag[]): Record<string, string> {
  const verzeichnis = mkdtempSync(join(tmpdir(), 'basis-undo-'));
  const protokoll = join(verzeichnis, 'undo-protokoll.json');
  writeFileSync(protokoll, JSON.stringify(eintraege));
  return {
    ...backend.env,
    BASIS_LAUF_ID: 'undo-lauf',
    BASIS_UNDO_PROTOKOLL: protokoll,
    BASIS_PAKET_PFAD: PAKET,
    BASIS_SESSIONS_PFAD: join(verzeichnis, 'sessions'),
    BASIS_LAUF_PFAD: verzeichnis,
    BASIS_APP_URL: 'http://127.0.0.1:1',
    BASIS_IDP_URL: 'http://idp.invalid',
  };
}

function datei(): string {
  const pfad = join(mkdtempSync(join(tmpdir(), 'basis-objekt-')), 'objekt.txt');
  writeFileSync(pfad, 'angelegt');
  return pfad;
}

test('Undo-Lauf der Runtime ruft die Handler des Pakets und meldet je Objekt das Ergebnis', async () => {
  const backend = await fakeBackend();
  const vorhanden = datei();
  const geloescht = join(mkdtempSync(join(tmpdir(), 'basis-objekt-')), 'weg.txt');
  const eintraege = [
    eintrag(3, 'undo/datei.ts', { datei: vorhanden }),
    eintrag(2, 'undo/datei.ts', { datei: geloescht }),
  ];

  let ergebnis;
  try {
    ergebnis = await fuehreAus(undefined, undoEnv(backend, eintraege), [`--config=${KONFIG}`]);
  } finally {
    backend.stop();
  }

  expect(ende(ergebnis)).toEqual({ basis: 1, typ: 'ende', status: 'bestanden' });
  expect(ergebnis.exitCode).toBe(0);
  expect(existsSync(vorhanden)).toBe(false);
  expect(backend.ereignisse).toEqual([
    { basis: 1, typ: 'undo-ergebnis', nr: 3, objektTyp: 'antrag', id: 'A3', status: 'zurueckgebaut' },
    { basis: 1, typ: 'undo-ergebnis', nr: 2, objektTyp: 'antrag', id: 'A2', status: 'uebersprungen', meldung: 'Datei existiert nicht mehr' },
  ]);
  expect(ergebnis.ereignisse.filter((e) => e.typ === 'schritt' && e.status === 'ok').map((e) => (e as { name: string }).name)).toEqual([
    'Undo antrag A3',
    'Undo antrag A2',
  ]);
});

test('Ein fehlgeschlagener Gegenschritt macht den Undo-Lauf fehlgeschlagen, die übrigen laufen weiter', async () => {
  const backend = await fakeBackend();
  const vorhanden = datei();
  const eintraege = [eintrag(2, 'undo/kaputt-undo.ts'), eintrag(1, 'undo/datei.ts', { datei: vorhanden })];

  let ergebnis;
  try {
    ergebnis = await fuehreAus(undefined, undoEnv(backend, eintraege), [`--config=${KONFIG}`]);
  } finally {
    backend.stop();
  }

  expect(ende(ergebnis)).toMatchObject({ status: 'fehlgeschlagen', fehler: { klasse: 'tool' } });
  expect(JSON.stringify(ende(ergebnis))).toContain('1 Objekte nicht zurückgebaut (antrag A2: Gegenschritt kaputt)');
  expect(existsSync(vorhanden)).toBe(false);
  expect(backend.ereignisse.map((e) => e.status)).toEqual(['fehlgeschlagen', 'zurueckgebaut']);
});

test('Ohne Protokoll-Pfad scheitert der Undo-Lauf mit klarer Meldung', async () => {
  const backend = await fakeBackend();
  let ergebnis;
  try {
    ergebnis = await fuehreAus(undefined, backend.env, [`--config=${KONFIG}`]);
  } finally {
    backend.stop();
  }

  expect(JSON.stringify(ende(ergebnis))).toContain('BASIS_UNDO_PROTOKOLL fehlt');
});
