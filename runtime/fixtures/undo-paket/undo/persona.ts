import type { UndoKontext } from '../../../src/index.js';

// Der Handler öffnet die App als die Persona des Eintrags und prüft, dass deren Login im Undo-Lauf gilt.
export async function check({ params, als }: UndoKontext) {
  return als(String(params.persona), async (seite) => {
    await seite.goto(String(params.appUrl));
    return (await seite.locator('#benutzer').textContent()) === `Angemeldet als ${params.persona}`;
  });
}

export function undo() {}
