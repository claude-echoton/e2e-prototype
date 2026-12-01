# UI-Design

Entscheidung nach Prototyp-Vergleich dreier Varianten (Master-Detail, Tabelle mit Drawer, Karten mit Dialog). Gewählt: Master-Detail mit Tabs. Der Prototyp liegt auf dem Branch `prototype/ui-design` (`docs/design/prototype-ui.html`), nicht auf `main`.

Umsetzung mit Angular Material (`mat-tree`, `mat-tab-group`, `mat-table`, `mat-dialog`). Die Oberfläche nutzt die gesamte Breite, nur Deutsch, semantisches HTML und Tastaturbedienung.

## Layout

- **App-Leiste:** Titel, Paketname und -version, Tabs.
- **Warnzeile:** direkt unter der App-Leiste über allen Tabs, solange Paketwarnungen unbestätigt sind. "Zur Kenntnis genommen" blendet sie aus.
- **Tab Szenarien:**
  - Links der Baum (Bereich, Feature, Szenario) mit Statuspunkt, Smoke-Stern, Entwurfs-Chip.
  - Mitte oben die Details: Szenariotext, Pfad, Rückbau, Badges (Entwurf, Code veraltet, nicht verfügbar mit Grund), Namensfeld, "Starten" und "Nur Daten anlegen".
  - Mitte unten die Laufansicht: Fortschritt, Schritte, Objekte, Ergebnisse, Undo, Fehlerklasse, Report, Ausgabe, Abbrechen.
- **Tab Offenes Undo (Zähler):** je Lauf die offenen Objekte, "Undo starten", "Lauf anzeigen", "Verwerfen" mit Rückfrage.
- **Tab Warteschlange (Zähler):** aktueller und wartende Läufe mit Abbrechen.
- **Tab Historie:** Tabelle der jüngsten Läufe.
- **Tab Hinweise (Zähler unbestätigter Warnungen):** Paketwarnungen und Smoke-Empfehlung.

## Verhalten

- Ein Szenario ohne Rückbau (`reversibility: none`) verlangt vor dem Start eine Bestätigung im Dialog.
- Die Bestätigung der Warnzeile gilt im Prototyp nur bis zum Neuladen. Offen für die Umsetzung: pro Browser-Sitzung oder dauerhaft. Eine neue Paketversion mit neuen Warnungen zeigt die Zeile wieder.
- Die Seitenleiste ist sticky und muss die Höhe der Warnzeile berücksichtigen.
