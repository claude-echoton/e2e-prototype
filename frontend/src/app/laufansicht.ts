import { Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import {
  FEHLERKLASSE_TEXT,
  istBeendet,
  istWebLink,
  LaufVerlauf,
  mailtoLink,
  REPORT_HINWEIS,
  reportUrl,
  START_VERLAUF,
  STATUS_TEXT,
  wendeAn,
} from './lauf';
import { LaufService } from './lauf.service';

@Component({
  selector: 'app-laufansicht',
  templateUrl: './laufansicht.html',
})
export class Laufansicht {
  private readonly service = inject(LaufService);

  readonly laufId = input.required<string>();
  readonly szenarioId = input.required<string>();
  readonly paketVersion = input.required<string>();
  readonly beendet = output<void>();

  protected readonly istWebLink = istWebLink;
  protected readonly verlauf = signal<LaufVerlauf>(START_VERLAUF);
  protected readonly verbindungsfehler = signal(false);
  protected readonly statusText = computed(() => STATUS_TEXT[this.verlauf().status]);
  protected readonly fehlerklasseText = computed(() => {
    const klasse = this.verlauf().fehlerklasse;
    return klasse ? FEHLERKLASSE_TEXT[klasse] : null;
  });

  protected readonly reportHinweis = REPORT_HINWEIS;
  protected readonly reportUrl = computed(() => reportUrl(this.laufId()));
  private readonly supportEmail = signal<string | null>(null);
  protected readonly mailto = computed(() =>
    mailtoLink(this.supportEmail(), {
      szenarioId: this.szenarioId(),
      laufId: this.laufId(),
      paketVersion: this.paketVersion(),
      fehlerklasse: this.verlauf().fehlerklasse,
      fehlermeldung: this.verlauf().fehlermeldung,
    }),
  );

  constructor() {
    effect((aufraeumen) => {
      const id = this.laufId();
      untracked(() => {
        this.verlauf.set(START_VERLAUF);
        this.verbindungsfehler.set(false);
        this.supportEmail.set(null);
      });
      const abo = this.service.ereignisse(id).subscribe({
        next: (ereignis) => {
          this.verlauf.update((v) => wendeAn(v, ereignis));
          if (ereignis.typ === 'status' && istBeendet(this.verlauf().status)) {
            if (this.verlauf().status === 'fehlgeschlagen') {
              this.service.supportEmail().subscribe({ next: (m) => this.supportEmail.set(m), error: () => undefined });
            }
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
