import { test, schritt, anmelden, registerUndo } from '../src/index.js';

// Beispiel für registerUndo
test('Antrag anlegen mit Undo-Eintrag', async ({ browser }) => {
  await schritt('Als antragsteller anmelden', () => anmelden(browser, 'antragsteller'));
  await schritt('Antrag 4711 anlegen', async () => {
    // Die Dummy-App kennt keine Anträge, das Anlegen steht stellvertretend für den Aufruf der App.
    await registerUndo({
      typ: 'antrag',
      id: '4711',
      handler: 'undo/antrag.ts',
      params: { antragId: '4711', persona: 'antragsteller' },
    });
  });
});
