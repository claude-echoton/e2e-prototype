import { test } from '@playwright/test';
import { readFile } from 'node:fs/promises';
import { personas, type Personas } from './anmelden.js';
import { meldeAnBackend } from './loopback.js';
import { schritt } from './schritt.js';
import { benoetigtePersonas, fuehreUndoAus, ladeHandlerAusPaket, type UndoProtokollEintrag } from './undo.js';

function pflicht(name: string): string {
  const wert = process.env[name];
  if (!wert) throw new Error(`Umgebungsvariable ${name} fehlt: Der Undo-Lauf läuft nicht unter der Basis`);
  return wert;
}

/** Der Undo-Lauf (ADR 0002): liest das Protokoll, loggt die Personas ein und ruft je Eintrag `check` und `undo` des Pakets. */
test('Undo', async ({ browser }) => {
  const eintraege = JSON.parse(await readFile(pflicht('BASIS_UNDO_PROTOKOLL'), 'utf8')) as UndoProtokollEintrag[];
  const namen = benoetigtePersonas(eintraege);
  // Ohne Login einer benötigten Persona läuft kein Gegenschritt: Der Lauf scheitert als Umgebungsfehler, alle Einträge bleiben offen
  const sitzungen: Personas | undefined = namen.length > 0 ? await schritt('Personas anmelden', () => personas(browser, namen)) : undefined;

  const zusammenfassung = await fuehreUndoAus(eintraege, {
    ladeHandler: ladeHandlerAusPaket(pflicht('BASIS_PAKET_PFAD')),
    kontext: (e) => ({
      typ: e.typ,
      id: e.id,
      params: e.params,
      als: (persona, aktion) => {
        if (!sitzungen) throw new Error(`Persona '${persona}' fehlt: params.persona des Eintrags nennt sie nicht`);
        return sitzungen.als(persona, aktion);
      },
    }),
    melde: (e, status, meldung) =>
      meldeAnBackend({ basis: 1, typ: 'undo-ergebnis', nr: e.nr, objektTyp: e.typ, id: e.id, status, ...(meldung ? { meldung } : {}) }),
    schritt,
  });

  if (zusammenfassung.fehlgeschlagen.length > 0) {
    const f = zusammenfassung.fehlgeschlagen.map((x) => `${x.typ} ${x.id}: ${x.meldung}`).join('; ');
    throw new Error(`${zusammenfassung.fehlgeschlagen.length} Objekte nicht zurückgebaut (${f})`);
  }
});
