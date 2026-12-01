# 0003: Angular Material für die UI

Status: akzeptiert (2026-12-01)

## Kontext

Die UI ist funktional, hat aber keine Gestaltung (`frontend/src/styles.css` hat 7 Zeilen). Das UI-Design steht in `docs/design/ui-design.md`: Baum, Tabs, Tabelle, Dialoge, Fortschritt. Das Tool läuft beim Kunden ohne Internetzugang (ADR 0001).

## Entscheidung

- **Komponentenbibliothek:** Angular Material (`@angular/material`, `@angular/cdk`) in der zum Angular-Major passenden Version, Material-3-Theme.
- **Komponenten:** unter anderem `mat-tree`, `mat-tab-group`, `mat-table`, `mat-dialog`, `mat-progress-bar`, `mat-chip`, `mat-button`.
- **Offline:** Schriften und Icons kommen aus npm-Paketen (zum Beispiel `@fontsource/roboto`, `material-symbols`) und liegen im Bundle. Kein Google-Fonts-CDN, keine Laufzeitabrufe.
- **Barrierefreiheit:** Der saubere Standard bleibt Ziel (semantisches HTML, Tastaturbedienung), kein weitergehender Anspruch. Material und CDK liefern dafür die Grundlage.
- **Styling:** Theme über die Material-Theming-API, eigene Styles nur für Layout. Keine zweite UI-Bibliothek.

## Begründung

- Fertige, wartbare Komponenten für Baum, Tabs, Tabelle und Dialog sparen eigenen Code und Tests.
- Teil des Angular-Ökosystems, gleicher Releasezyklus wie das Framework.
- Material ist die Vorgabe des Auftraggebers.

## Konsequenzen

- Das Bundle wächst. Es liegt im Image, die Größe spielt beim Kunden keine Rolle, solange die Ladezeit im internen Netz akzeptabel bleibt.
- Angular-Updates ziehen `@angular/material` und `@angular/cdk` mit.
- Die bestehenden Frontend-Tests (Coverage mindestens 80 %, `docs/coverage.md`) müssen mit den neuen Komponenten weiter laufen. Testselektoren auf CSS-Klassen und Rollen sind anzupassen.
- Der Prototyp bildet Material nur in reinem CSS nach (Branch `prototype/ui-design`). Abweichungen im Detail sind zu erwarten.
