# Vertrag Backend und Runtime (Version 1)

Beide Seiten testen gegen dieselben Dateien, siehe ADR 0001, Abschnitt "Schnittstelle Backend und Runtime".

- `v1/reporter-ereignisse.jsonl`: Ereignisse, die der Reporter der Runtime für ein Szenario mit einem bestandenen und einem
  fehlgeschlagenen Schritt auf stdout schreibt. `dauerMs` ist normalisiert auf `0`, `<nachricht>` steht für den Text der Fehlermeldung.
  Runtime-Test: `runtime/tests/vertrag.spec.ts`. Backend-Test: `EreignisAuswertungTest`.
- `v1/loopback-schritt.json`: Body eines Aufrufs von `POST /intern/laeufe/<lauf-id>/ereignisse` mit `Authorization: Bearer <token>`.
  Runtime-Test: `runtime/tests/vertrag.spec.ts`. Backend-Test: `EreignisAuswertungTest`.
- `v1/loopback-undo.json`: Body eines Aufrufs von `POST /intern/laeufe/<lauf-id>/undo` (Undo-Eintrag, ADR 0002) mit `Authorization: Bearer <token>`, Antwort `204`.
  Runtime-Test: `runtime/tests/vertrag.spec.ts`. Backend-Test: `UndoAnfrageTest`.
- `v1/loopback-undo-ergebnis.json`: Body eines Aufrufs von `POST /intern/laeufe/<lauf-id>/ereignisse` im Undo-Lauf (Ergebnis eines Gegenschritts, ADR 0002), Antwort `204`.
  Status: `zurueckgebaut`, `uebersprungen` (Zustand weicht ab, mit Warnung) oder `fehlgeschlagen`. Runtime-Test: `runtime/tests/vertrag.spec.ts`. Backend-Test: `EreignisAuswertungTest`.
- `v1/loopback-ergebnis.json`: Body eines Aufrufs von `POST /intern/laeufe/<lauf-id>/ereignisse` mit `Authorization: Bearer <token>` für `reportResult` (Ereignistyp `ergebnis`: `art` `id`, `login` oder `link`, `name`, `wert`; ein Link beginnt mit `http://` oder `https://`), Antwort `204`.
  Runtime-Test: `runtime/tests/vertrag.spec.ts`. Backend-Test: `EreignisAuswertungTest`.
