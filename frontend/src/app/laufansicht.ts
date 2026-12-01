import { Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { FEHLERKLASSE_TEXT, istBeendet, LaufVerlauf, START_VERLAUF, STATUS_TEXT, wendeAn } from './lauf';
import { LaufService } from './lauf.service';

@Component({
  selector: 'app-laufansicht',
  templateUrl: './laufansicht.html',
})
export class Laufansicht {
  private readonly service = inject(LaufService);

  readonly laufId = input.required<string>();
  readonly beendet = output<void>();

  protected readonly verlauf = signal<LaufVerlauf>(START_VERLAUF);
  protected readonly verbindungsfehler = signal(false);
  protected readonly statusText = computed(() => STATUS_TEXT[this.verlauf().status]);
  protected readonly fehlerklasseText = computed(() => {
    const klasse = this.verlauf().fehlerklasse;
    return klasse ? FEHLERKLASSE_TEXT[klasse] : null;
  });

  constructor() {
    effect((aufraeumen) => {
      const id = this.laufId();
      untracked(() => {
        this.verlauf.set(START_VERLAUF);
        this.verbindungsfehler.set(false);
      });
      const abo = this.service.ereignisse(id).subscribe({
        next: (ereignis) => {
          this.verlauf.update((v) => wendeAn(v, ereignis));
          if (ereignis.typ === 'status' && istBeendet(this.verlauf().status)) {
            this.beendet.emit();
          }
        },
        error: () => {
          this.verbindungsfehler.set(true);
          this.beendet.emit();
        },
      });
      aufraeumen(() => abo.unsubscribe());
    });
  }
}
