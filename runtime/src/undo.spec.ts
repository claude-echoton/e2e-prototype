import { test } from '@playwright/test';
import { readFile } from 'node:fs/promises';
import { personas, type Personas } from './anmelden.js';
import { reportToBackend } from './loopback.js';
import { step } from './schritt.js';
import { benoetigtePersonas, fuehreUndoAus, ladeHandlerAusPaket, type UndoRunLogEntry } from './undo.js';

function pflicht(name: string): string {
  const wert = process.env[name];
  if (!wert) throw new Error(`Umgebungsvariable ${name} fehlt: Der Undo-Lauf läuft nicht unter der Basis`);
  return wert;
}

/** Der Undo-Lauf (ADR 0002): liest das Protokoll, loggt die Personas ein und ruft je Eintrag `check` und `undo` des Pakets. */
test('Undo', async ({ browser }) => {
  const eintraege = JSON.parse(await readFile(pflicht('BASIS_UNDO_RUN_LOG'), 'utf8')) as UndoRunLogEntry[];
  const namen = benoetigtePersonas(eintraege);
  // Ohne Login einer benötigten Persona läuft kein Gegenschritt: Der Lauf scheitert als Umgebungsfehler, alle Einträge bleiben offen
  const sitzungen: Personas | undefined = namen.length > 0 ? await step('Personas anmelden', () => personas(browser, namen)) : undefined;

  const zusammenfassung = await fuehreUndoAus(eintraege, {
    ladeHandler: ladeHandlerAusPaket(pflicht('BASIS_PACKAGE_PATH')),
    kontext: (e) => ({
      objectType: e.objectType,
      id: e.id,
      params: e.params,
      as: (persona, action) => {
        if (!sitzungen) throw new Error(`Persona '${persona}' fehlt: params.persona des Eintrags nennt sie nicht`);
        return sitzungen.as(persona, action);
      },
    }),
    melde: (e, status, meldung) =>
      reportToBackend({ basis: 1, type: 'undo-result', nr: e.nr, objectType: e.objectType, id: e.id, status, ...(meldung ? { message: meldung } : {}) }),
    schritt: step,
  });

  if (zusammenfassung.fehlgeschlagen.length > 0) {
    const f = zusammenfassung.fehlgeschlagen.map((x) => `${x.objectType} ${x.id}: ${x.meldung}`).join('; ');
    throw new Error(`${zusammenfassung.fehlgeschlagen.length} Objekte nicht zurückgebaut (${f})`);
  }
});
