import { test, step, signIn, registerUndo } from '../src/index.js';

// Beispiel für registerUndo
test('Antrag anlegen mit Undo-Eintrag', async ({ browser }) => {
  await step('Als antragsteller anmelden', () => signIn(browser, 'antragsteller'));
  await step('Antrag 4711 anlegen', async () => {
    // Die Dummy-App kennt keine Anträge, das Anlegen steht stellvertretend für den Aufruf der App.
    await registerUndo({
      objectType: 'antrag',
      id: '4711',
      handler: 'undo/antrag.ts',
      params: { antragId: '4711', persona: 'antragsteller' },
    });
  });
});
