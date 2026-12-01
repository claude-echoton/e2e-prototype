import { test, schritt, dataReady, reportResult, registerUndo } from '../src/index.js';

test('Antrag anlegen und einreichen', async () => {
  await schritt('Antrag 4711 anlegen', () =>
    registerUndo({ typ: 'antrag', id: '4711', handler: 'undo/antrag.ts', params: { antragId: '4711' } }),
  );
  await reportResult({ art: 'id', name: 'Antrag', wert: '4711' });
  await reportResult({ art: 'login', name: 'Antragsteller', wert: 'antragsteller' });
  await reportResult({ art: 'link', name: 'Antrag öffnen', wert: 'https://app.example/antraege/4711' });
  dataReady();
  await schritt('Antrag einreichen', async () => {
    console.log('Antrag eingereicht');
  });
});
