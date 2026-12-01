// Ersatz für Playwright Test in Backend-Tests: gibt den Inhalt der "Spec-Datei" aus und führt Direktiven aus.
// Direktiven: #sleep <ms>, #exit <n>, #env <NAME>, #loopback <json>, #loopback-falsches-token <json>, #undo <json>, #undo-ablehnung <json> (erwartet 400), #daten-bereit
// Undo-Lauf (BASIS_UNDO_PROTOKOLL gesetzt): meldet je Eintrag ein Ergebnis nach params.verhalten (ok, abweichend, fehler, haengt).
import { readFileSync } from 'node:fs';

if (process.env.BASIS_UNDO_PROTOKOLL) {
  const eintraege = JSON.parse(readFileSync(process.env.BASIS_UNDO_PROTOKOLL, 'utf8'));
  let fehlgeschlagen = 0;
  console.log(JSON.stringify({ basis: 1, typ: 'start' }));
  for (const e of eintraege) {
    const verhalten = e.params?.verhalten ?? 'ok';
    if (verhalten === 'haengt') {
      await new Promise((r) => setTimeout(r, 60_000));
    }
    const status = verhalten === 'abweichend' ? 'uebersprungen' : verhalten === 'fehler' ? 'fehlgeschlagen' : 'zurueckgebaut';
    if (status === 'fehlgeschlagen') fehlgeschlagen++;
    const antwort = await fetch(`${process.env.BASIS_LOOPBACK_URL}/intern/laeufe/${process.env.BASIS_LAUF_ID}/ereignisse`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', authorization: `Bearer ${process.env.BASIS_LAUF_TOKEN}` },
      body: JSON.stringify({ basis: 1, typ: 'undo-ergebnis', nr: e.nr, objektTyp: e.typ, id: e.id, status, meldung: status === 'zurueckgebaut' ? undefined : verhalten }),
    });
    if (antwort.status !== 204) {
      console.error(`Undo-Ergebnis lieferte ${antwort.status}`);
      process.exit(9);
    }
  }
  console.log(JSON.stringify(fehlgeschlagen
    ? { basis: 1, typ: 'ende', status: 'fehlgeschlagen', fehler: { klasse: 'assertion', nachricht: `${fehlgeschlagen} Objekte nicht zurückgebaut` } }
    : { basis: 1, typ: 'ende', status: 'bestanden' }));
  process.exit(fehlgeschlagen ? 1 : 0);
}

// Das Backend übergibt den Pfad als verankerten Regex (/pfad\.spec\.ts$)
const spec = process.argv[process.argv.length - 1].replace(/^\//, '').replace(/\$$/, '').replace(/\\(.)/g, '$1');
const zeilen = readFileSync(spec, 'utf8').split('\n');

const post = (body, token, ziel = 'ereignisse') =>
  fetch(`${process.env.BASIS_LOOPBACK_URL}/intern/laeufe/${process.env.BASIS_LAUF_ID}/${ziel}`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
    body,
  });

for (const zeile of zeilen) {
  if (zeile.startsWith('#sleep ')) {
    await new Promise((r) => setTimeout(r, Number(zeile.slice(7))));
  } else if (zeile.startsWith('#exit ')) {
    process.exit(Number(zeile.slice(6)));
  } else if (zeile === '#daten-bereit') {
    if (process.env.BASIS_DATEN_MODUS === '1') {
      console.log(JSON.stringify({ basis: 1, typ: 'ende', status: 'bestanden' }));
      process.exit(0);
    }
  } else if (zeile.startsWith('#env ')) {
    const name = zeile.slice(5);
    console.log(JSON.stringify({ basis: 1, typ: 'log', text: `${name}=${process.env[name] ?? '-'}` }));
  } else if (zeile.startsWith('#loopback ')) {
    const antwort = await post(zeile.slice(10), process.env.BASIS_LAUF_TOKEN);
    if (antwort.status !== 204) {
      console.error(`Loopback lieferte ${antwort.status}`);
      process.exit(9);
    }
  } else if (zeile.startsWith('#undo ')) {
    const antwort = await post(zeile.slice(6), process.env.BASIS_LAUF_TOKEN, 'undo');
    if (antwort.status !== 204) {
      console.error(`Undo lieferte ${antwort.status}`);
      process.exit(9);
    }
  } else if (zeile.startsWith('#undo-ablehnung ')) {
    const antwort = await post(zeile.slice(16), process.env.BASIS_LAUF_TOKEN, 'undo');
    if (antwort.status !== 400) {
      console.error(`Ungültiger Undo-Eintrag lieferte ${antwort.status}`);
      process.exit(9);
    }
  } else if (zeile.startsWith('#loopback-falsches-token ')) {
    const antwort = await post(zeile.slice(25), 'falsch');
    if (antwort.status !== 401) {
      console.error(`Falsches Token lieferte ${antwort.status}`);
      process.exit(9);
    }
  } else if (zeile.startsWith('!')) {
    console.error(zeile.slice(1));
  } else if (zeile.trim()) {
    console.log(zeile);
  }
}
