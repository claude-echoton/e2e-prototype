# 0002: Undo als Daten, nicht als Closure

Status: akzeptiert (2026-12-01)

## Kontext

Das Lauf-Protokoll muss Neustarts, Abstürze und Abbrüche überstehen. Ein Undo kann Stunden oder Tage nach dem Lauf stattfinden. Szenario und Backend laufen in getrennten Prozessen (ADR 0001).

## Entscheidung

- `registerUndo({ objectType, id, handler, params })` speichert den Namen eines Undo-Handlers und dessen Parameter als JSON im Lauf-Protokoll, nicht eine Funktion.
- Die Handler sind benannte Funktionen im Testpaket, z. B. `undo/antrag.ts`, jeweils mit einem `check`-Handler für den erwarteten Zustand.
- Ein Undo startet einen eigenen Playwright-Lauf im Modus "undo". Er liest das Protokoll, loggt die nötige Persona ein, prüft den Zustand und ruft die Handler auf.
- Ergebnis pro Objekt: zurückgebaut, übersprungen mit Warnung oder fehlgeschlagen.
- Das LLM erzeugt Handler und `check` zusammen mit dem Anlegen-Schritt, der Review prüft beides.

## Konsequenzen

- Handler dürfen nicht von Szenario-Zustand im Speicher abhängen. Sie bekommen alles über `params`.
- Ein Paket-Update darf Handler, die offene Protokolle referenzieren, nicht entfernen oder umbenennen. Das Tool warnt beim Start.
- Undo funktioniert auch für abgebrochene Läufe und nach Container-Neustarts.
