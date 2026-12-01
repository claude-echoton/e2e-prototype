import { isAbsolute, relative, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import type { Page, BrowserContext } from '@playwright/test';

export type UndoStatus = 'zurueckgebaut' | 'uebersprungen' | 'fehlgeschlagen';

/** Ein Eintrag des Lauf-Protokolls, wie das Backend ihn dem Undo-Lauf übergibt (ADR 0002). */
export interface UndoProtokollEintrag {
  nr: number;
  typ: string;
  id: string;
  handler: string;
  params: Record<string, unknown>;
}

/** Alles, was ein Handler über das Objekt weiß: nur das Protokoll, nie Zustand aus dem Szenario (ADR 0002). */
export interface UndoKontext {
  typ: string;
  id: string;
  params: Record<string, unknown>;
  /** Führt `aktion` in einem eigenen Browser-Kontext der Persona aus, die der Eintrag in `params.persona` nennt oder die der Aufruf wählt. */
  als<T>(personaName: string, aktion: (seite: Page, kontext: BrowserContext) => Promise<T>): Promise<T>;
}

/** Ergebnis von `check`: `true` oder `{ ok: true }`, wenn der erwartete Zustand vorliegt, sonst mit optionalem Hinweis. */
export type CheckErgebnis = boolean | { ok: boolean; hinweis?: string };

/** Ein Undo-Handler im Testpaket: ein Modul mit den benannten Exporten `check` und `undo`. */
export interface UndoHandler {
  check(kontext: UndoKontext): CheckErgebnis | Promise<CheckErgebnis>;
  undo(kontext: UndoKontext): void | Promise<void>;
}

export interface UndoAbhaengigkeiten {
  /** Lädt das Handler-Modul des Pakets, `handler` ist der Pfad relativ zum Paket. */
  ladeHandler(handler: string): Promise<unknown>;
  kontext(eintrag: UndoProtokollEintrag): UndoKontext;
  /** Meldet das Ergebnis an das Backend. Wirft, wenn das Backend es nicht annimmt. */
  melde(eintrag: UndoProtokollEintrag, status: UndoStatus, meldung?: string): Promise<void>;
  /** Fasst einen Gegenschritt als Schritt im Live-Fortschritt zusammen. */
  schritt<T>(name: string, ausfuehren: () => Promise<T>): Promise<T>;
}

export interface UndoZusammenfassung {
  zurueckgebaut: number;
  uebersprungen: number;
  fehlgeschlagen: { nr: number; typ: string; id: string; meldung: string }[];
}

function pruefeHandler(modul: unknown, pfad: string): UndoHandler {
  const m = modul as Partial<UndoHandler> | null;
  if (typeof m?.check !== 'function' || typeof m?.undo !== 'function') {
    throw new Error(`Handler '${pfad}' exportiert nicht beide Funktionen 'check' und 'undo'`);
  }
  return m as UndoHandler;
}

function normalisiere(ergebnis: CheckErgebnis): { ok: boolean; hinweis?: string } {
  return typeof ergebnis === 'boolean' ? { ok: ergebnis } : ergebnis;
}

function fehlertext(fehler: unknown): string {
  return (fehler instanceof Error ? fehler.message : String(fehler)).split('\n')[0].slice(0, 500);
}

/**
 * Baut die Objekte des Protokolls in der übergebenen Reihenfolge zurück. Vor jedem Gegenschritt läuft `check`: Weicht der
 * Zustand ab, wird das Objekt übersprungen und der Hinweis gemeldet. Ein fehlgeschlagener Gegenschritt stoppt die übrigen
 * nicht, sein Ergebnis steht im Protokoll und der Eintrag bleibt offen.
 */
export async function fuehreUndoAus(eintraege: UndoProtokollEintrag[], deps: UndoAbhaengigkeiten): Promise<UndoZusammenfassung> {
  const zusammenfassung: UndoZusammenfassung = { zurueckgebaut: 0, uebersprungen: 0, fehlgeschlagen: [] };
  for (const eintrag of eintraege) {
    let status: UndoStatus;
    let meldung: string | undefined;
    try {
      const handler = pruefeHandler(await deps.ladeHandler(eintrag.handler), eintrag.handler);
      const kontext = deps.kontext(eintrag);
      const ergebnis = await deps.schritt(`Undo ${eintrag.typ} ${eintrag.id}`, async () => {
        const pruefung = normalisiere(await handler.check(kontext));
        if (!pruefung.ok) return { uebersprungen: pruefung.hinweis ?? 'Zustand weicht vom erwarteten ab' };
        await handler.undo(kontext);
        return {};
      });
      if ('uebersprungen' in ergebnis) {
        status = 'uebersprungen';
        meldung = ergebnis.uebersprungen;
      } else {
        status = 'zurueckgebaut';
      }
    } catch (fehler) {
      status = 'fehlgeschlagen';
      meldung = fehlertext(fehler);
    }
    if (status === 'zurueckgebaut') zusammenfassung.zurueckgebaut++;
    else if (status === 'uebersprungen') zusammenfassung.uebersprungen++;
    else zusammenfassung.fehlgeschlagen.push({ nr: eintrag.nr, typ: eintrag.typ, id: eintrag.id, meldung: meldung ?? '' });
    await deps.melde(eintrag, status, meldung);
  }
  return zusammenfassung;
}

/** Löst den Handler-Pfad innerhalb des Pakets auf und lädt das Modul. Pfade aus dem Protokoll dürfen das Paket nicht verlassen. */
export function ladeHandlerAusPaket(paketPfad: string): (handler: string) => Promise<unknown> {
  const wurzel = resolve(paketPfad);
  return async (handler) => {
    const ziel = resolve(wurzel, handler);
    const rel = relative(wurzel, ziel);
    if (rel === '' || rel.startsWith('..') || isAbsolute(rel)) {
      throw new Error(`Handler '${handler}' liegt außerhalb des Pakets`);
    }
    try {
      return await import(pathToFileURL(ziel).href);
    } catch (fehler) {
      throw new Error(`Handler '${handler}' nicht ladbar: ${fehlertext(fehler)}`);
    }
  };
}

/** Die Personas, die die Handler brauchen: `params.persona` jedes Eintrags, ohne Duplikate. */
export function benoetigtePersonas(eintraege: UndoProtokollEintrag[]): string[] {
  const namen = eintraege.map((e) => e.params.persona).filter((p): p is string => typeof p === 'string' && p !== '');
  return [...new Set(namen)];
}
