import type { UndoContext } from '../../../src/index.js';

// The handler opens the app as the entry's persona and checks that its login holds in the undo run.
export async function check({ params, as }: UndoContext) {
  return as(String(params.persona), async (page) => {
    await page.goto(String(params.appUrl));
    return (await page.locator('#benutzer').textContent()) === `Angemeldet als ${params.persona}`;
  });
}

export function undo() {}
