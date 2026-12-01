import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, map, of, startWith } from 'rxjs';
import { Knoten } from './knoten';
import { baueBaum, Szenario } from './szenario';
import { SzenarioService } from './szenario.service';

@Component({
  imports: [Knoten],
  selector: 'app-root',
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App {
  private readonly service = inject(SzenarioService);

  protected readonly gewaehlt = signal<Szenario | undefined>(undefined);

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
}
