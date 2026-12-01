import { Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import {
  ausProtokoll,
  FEHLERKLASSE_TEXT,
  istBeendet,
  Lauf,
  LaufModus,
  istWebLink,
  LaufVerlauf,
  mailtoLink,
  offeneObjekte,
  REPORT_HINWEIS,
  reportUrl,
  START_VERLAUF,
  STATUS_TEXT,
  UNDO_STATUS_TEXT,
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
  /** Beim Undo-Lauf kommen die Ergebnisse über den Live-Strom, nicht aus dem Protokoll des Laufs. */
  readonly modus = input<LaufModus>('lauf');
  readonly beendet = output<void>();
  readonly undoGestartet = output<Lauf>();
  readonly undoVerworfen = output<void>();

  protected readonly undoStatusText = UNDO_STATUS_TEXT;
  protected readonly undoFehler = signal<string | null>(null);
  protected readonly verwerfenFrage = signal(false);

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

  protected readonly offene = computed(() => offeneObjekte(this.verlauf().objekte));
  protected readonly undoMoeglich = computed(
    () => this.modus() === 'lauf' && istBeendet(this.verlauf().status) && this.offene().length > 0,
  );

  protected undoStarten(): void {
    this.undoFehler.set(null);
    this.service.undoStarten(this.laufId()).subscribe({
      next: (lauf) => this.undoGestartet.emit(lauf),
      error: () => this.undoFehler.set('Der Undo konnte nicht gestartet werden.'),
    });
  }

  protected verwerfen(): void {
    this.undoFehler.set(null);
    this.verwerfenFrage.set(false);
    this.service.undoVerwerfen(this.laufId()).subscribe({
      next: () => {
        this.protokollLaden();
        this.undoVerworfen.emit();
      },
      error: () => this.undoFehler.set('Die Einträge konnten nicht verworfen werden.'),
    });
  }

  /** Das Protokoll kennt den Stand je Objekt, der Live-Strom nur die Registrierung. */
  private protokollLaden(): void {
    const id = this.laufId();
    this.service.protokoll(id).subscribe({
      next: (eintraege) => {
        if (id === this.laufId()) {
          this.verlauf.update((v) => ({ ...v, objekte: ausProtokoll(eintraege) }));
        }
      },
      error: () => undefined,
    });
  }

  constructor() {
    effect((aufraeumen) => {
      const id = this.laufId();
      untracked(() => {
        this.verlauf.set(START_VERLAUF);
        this.verbindungsfehler.set(false);
        this.supportEmail.set(null);
        this.undoFehler.set(null);
        this.verwerfenFrage.set(false);
      });
      const abo = this.service.ereignisse(id).subscribe({
        next: (ereignis) => {
          this.verlauf.update((v) => wendeAn(v, ereignis));
          if (ereignis.typ === 'status' && istBeendet(this.verlauf().status)) {
            if (this.verlauf().status === 'fehlgeschlagen') {
              this.service.supportEmail().subscribe({ next: (m) => this.supportEmail.set(m), error: () => undefined });
            }
            if (this.modus() === 'lauf') {
              this.protokollLaden();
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
