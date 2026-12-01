import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { catchError, map, of, startWith, switchMap, timer } from 'rxjs';
import { Historie } from './historie';
import { Knoten } from './knoten';
import { Lauf, OffenerUndo, Warteschlange } from './lauf';
import { LaufService } from './lauf.service';
import { Laufansicht } from './laufansicht';
import { baueBaum, REVERSIBILITAET_TEXT, smokeSzenarien, Szenario } from './szenario';
import { SzenarioService } from './szenario.service';

@Component({
  imports: [Historie, Knoten, Laufansicht],
  selector: 'app-root',
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App {
  private readonly service = inject(SzenarioService);
  private readonly laufService = inject(LaufService);

  protected readonly gewaehlt = signal<Szenario | undefined>(undefined);
  protected readonly laeufe = signal<Record<string, Lauf>>({});
  protected readonly aktiverLauf = signal<Lauf | undefined>(undefined);
  protected readonly startFehler = signal(false);
  protected readonly warteschlange = signal<Warteschlange>({ aktuell: null, wartend: [] });
  protected readonly abbruchFehler = signal(false);
  protected readonly historie = signal<Lauf[]>([]);
  protected readonly name = signal('');
  protected readonly bestaetigung = signal<{ szenario: Szenario; datenModus: boolean } | undefined>(undefined);
  protected readonly reversibilitaetText = REVERSIBILITAET_TEXT;
  protected readonly offeneUndo = signal<OffenerUndo[]>([]);
  protected readonly verwerfenFuer = signal<string | undefined>(undefined);
  protected readonly verwerfenFehler = signal(false);

  /** Hinweise zum Paket-Update, z. B. ein fehlender Undo-Handler; schlägt der Abruf fehl, bleibt die Liste leer. */
  protected readonly paketWarnungen = toSignal(
    this.service.paket().pipe(
      map((paket) => paket.warnungen),
      catchError(() => of([] as string[])),
    ),
    { initialValue: [] as string[] },
  );

  private readonly zustand = toSignal(
    this.service.laden().pipe(
      map((szenarien) => ({ szenarien, fehler: false })),
      catchError(() => of({ szenarien: [] as Szenario[], fehler: true })),
      startWith(undefined),
    ),
  );

  protected readonly laedt = computed(() => this.zustand() === undefined);
  protected readonly fehler = computed(() => this.zustand()?.fehler ?? false);
  protected readonly baum = computed(() => baueBaum(this.zustand()?.szenarien ?? []));
  protected readonly smoke = computed(() => smokeSzenarien(this.zustand()?.szenarien ?? []).filter((s) => s.verfuegbar));
  protected readonly titel = computed(
    () => new Map((this.zustand()?.szenarien ?? []).map((s) => [s.id, s.titel] as const)),
  );
  protected readonly ausgelastet = computed(() => {
    const q = this.warteschlange();
    return q.aktuell !== null || q.wartend.length > 0;
  });

  constructor() {
    this.laeufeLaden();
    this.historieLaden();
    this.offeneUndoLaden();
    timer(0, 3000)
      .pipe(
        switchMap(() => this.laufService.warteschlange().pipe(catchError(() => of(undefined)))),
        takeUntilDestroyed(),
      )
      .subscribe((q) => q && this.warteschlangeUebernehmen(q));
  }

  protected szenarioVon(lauf: Lauf): Szenario | undefined {
    return this.zustand()?.szenarien.find((s) => s.id === lauf.szenarioId);
  }

  /** Zeigt einen früheren Lauf, damit sich sein Undo dort starten lässt. */
  protected anzeigen(szenario: Szenario, lauf: Lauf): void {
    this.gewaehlt.set(szenario);
    this.aktiverLauf.set(lauf);
  }

  protected undoGestartet(undo: Lauf): void {
    this.aktiverLauf.set(undo);
    this.warteschlangeLaden();
  }

  protected verwerfen(lauf: Lauf): void {
    this.verwerfenFuer.set(undefined);
    this.verwerfenFehler.set(false);
    this.laufService.undoVerwerfen(lauf.id).subscribe({
      next: () => this.offeneUndoLaden(),
      error: () => {
        this.verwerfenFehler.set(true);
        this.offeneUndoLaden();
      },
    });
  }

  protected offeneUndoLaden(): void {
    this.laufService.offeneUndo().subscribe({
      next: (liste) => this.offeneUndo.set(liste),
      error: () => undefined,
    });
  }

  protected titelVon(lauf: Lauf): string {
    return this.titel().get(lauf.szenarioId) ?? lauf.szenarioId;
  }

  protected abbrechen(lauf: Lauf): void {
    this.abbruchFehler.set(false);
    this.laufService.abbrechen(lauf.id).subscribe({
      next: () => this.aktualisieren(),
      error: () => {
        this.abbruchFehler.set(true);
        this.aktualisieren();
      },
    });
  }

  private aktualisieren(): void {
    this.warteschlangeLaden();
    this.laeufeLaden();
    this.historieLaden();
    this.offeneUndoLaden();
  }

  private historieLaden(): void {
    this.laufService.historie().subscribe({
      next: (liste) => this.historie.set(liste),
      error: () => undefined,
    });
  }

  protected warteschlangeLaden(): void {
    this.laufService.warteschlange().subscribe({
      next: (q) => this.warteschlangeUebernehmen(q),
      error: () => undefined,
    });
  }

  /** Verschwindet ein Lauf aus der Warteschlange, hat er geendet: die Statusliste im Baum nachziehen. */
  private warteschlangeUebernehmen(q: Warteschlange): void {
    const ids = (w: Warteschlange) => [w.aktuell, ...w.wartend].flatMap((l) => (l ? [l.id] : []));
    const neu = new Set(ids(q));
    if (ids(this.warteschlange()).some((id) => !neu.has(id))) {
      this.laeufeLaden();
      this.historieLaden();
    }
    this.warteschlange.set(q);
  }

  protected starten(szenario: Szenario, datenModus = false): void {
    this.gewaehlt.set(szenario);
    this.startFehler.set(false);
    if (szenario.reversibilitaet === 'nicht-moeglich') {
      this.bestaetigung.set({ szenario, datenModus });
      return;
    }
    this.bestaetigung.set(undefined);
    this.losstarten(szenario, datenModus, false);
  }

  protected bestaetigen(): void {
    const offen = this.bestaetigung();
    if (offen) {
      this.bestaetigung.set(undefined);
      this.losstarten(offen.szenario, offen.datenModus, true);
    }
  }

  protected bestaetigungVerwerfen(): void {
    this.bestaetigung.set(undefined);
  }

  private losstarten(szenario: Szenario, datenModus: boolean, bestaetigt: boolean): void {
    this.laufService.starten(szenario.id, this.name(), datenModus, bestaetigt).subscribe({
      next: (lauf) => {
        this.historieLaden();
        this.aktiverLauf.set(lauf);
        this.laeufe.update((l) => ({ ...l, [lauf.szenarioId]: lauf }));
        this.warteschlangeLaden();
      },
      error: () => this.startFehler.set(true),
    });
  }

  protected laufEnde(): void {
    this.aktualisieren();
  }

  protected laeufeLaden(): void {
    this.laufService.letzte().subscribe({
      next: (liste) =>
        this.laeufe.update((aktuell) => {
          const neu = { ...aktuell };
          for (const lauf of liste) {
            const vorhanden = neu[lauf.szenarioId];
            if (!vorhanden || vorhanden.angelegtAm <= lauf.angelegtAm) {
              neu[lauf.szenarioId] = lauf;
            }
          }
          return neu;
        }),
      error: () => undefined,
    });
  }
}
