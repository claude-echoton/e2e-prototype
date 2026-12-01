import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, map, of, startWith } from 'rxjs';
import { Knoten } from './knoten';
import { Lauf } from './lauf';
import { LaufService } from './lauf.service';
import { Laufansicht } from './laufansicht';
import { baueBaum, Szenario } from './szenario';
import { SzenarioService } from './szenario.service';

@Component({
  imports: [Knoten, Laufansicht],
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
  protected readonly startGesperrt = signal(false);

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

  constructor() {
    this.laeufeLaden();
  }

  protected starten(szenario: Szenario): void {
    this.gewaehlt.set(szenario);
    this.startFehler.set(false);
    this.startGesperrt.set(true);
    this.laufService.starten(szenario.id).subscribe({
      next: (lauf) => {
        this.aktiverLauf.set(lauf);
        this.laeufe.update((l) => ({ ...l, [lauf.szenarioId]: lauf }));
      },
      error: () => {
        this.startFehler.set(true);
        this.startGesperrt.set(false);
      },
    });
  }

  protected laufEnde(): void {
    this.startGesperrt.set(false);
    this.laeufeLaden();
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
