import { test, step, signIn, registerUndo } from '../src/index.js';

// Example for registerUndo
test('Create application with undo entry', async ({ browser }) => {
  await step('Als antragsteller anmelden', () => signIn(browser, 'antragsteller'));
  await step('Antrag 4711 anlegen', async () => {
    // The dummy app has no applications; creating one stands in for calling the app.
    await registerUndo({
      objectType: 'antrag',
      id: '4711',
      handler: 'undo/antrag.ts',
      params: { antragId: '4711', persona: 'antragsteller' },
    });
  });
});
