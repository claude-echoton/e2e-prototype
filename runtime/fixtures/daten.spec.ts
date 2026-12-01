import { test, step, dataReady, reportResult, registerUndo } from '../src/index.js';

test('Antrag anlegen und einreichen', async () => {
  await step('Antrag 4711 anlegen', () =>
    registerUndo({ objectType: 'antrag', id: '4711', handler: 'undo/antrag.ts', params: { antragId: '4711' } }),
  );
  await reportResult({ kind: 'id', name: 'Antrag', value: '4711' });
  await reportResult({ kind: 'login', name: 'Antragsteller', value: 'antragsteller' });
  await reportResult({ kind: 'link', name: 'Antrag öffnen', value: 'https://app.example/antraege/4711' });
  dataReady();
  await step('Antrag einreichen', async () => {
    console.log('Antrag eingereicht');
  });
});
