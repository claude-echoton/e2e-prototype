import { Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import {
  fromRunLog,
  ERROR_CLASS_TEXT,
  isFinished,
  Run,
  RunMode,
  isWebLink,
  RunProgress,
  mailtoLink,
  openObjects,
  REPORT_NOTICE,
  reportUrl,
  INITIAL_PROGRESS,
  STATUS_TEXT,
  UNDO_STATUS_TEXT,
  applyEvent,
} from './run';
import { RunService } from './run.service';

@Component({
  imports: [MatButtonModule, MatIconModule, MatProgressBarModule],
  styleUrl: './run-view.css',
  selector: 'app-run-view',
  templateUrl: './run-view.html',
})
export class RunView {
  private readonly service = inject(RunService);

  readonly runId = input.required<string>();
  readonly scenarioId = input.required<string>();
  readonly packageVersion = input.required<string>();
  /** In an undo run the results arrive via the live stream, not from the run's log. */
  readonly mode = input<RunMode>('run');
  readonly finished = output<void>();
  readonly undoStarted = output<Run>();
  readonly undoDiscarded = output<void>();

  protected readonly undoStatusText = UNDO_STATUS_TEXT;
  protected readonly undoError = signal<string | null>(null);
  protected readonly discardQuestion = signal(false);

  protected readonly isWebLink = isWebLink;
  protected readonly progress = signal<RunProgress>(INITIAL_PROGRESS);
  protected readonly running = computed(() => !isFinished(this.progress().status));
  protected readonly connectionError = signal(false);
  protected readonly statusText = computed(() => STATUS_TEXT[this.progress().status]);
  protected readonly errorClassText = computed(() => {
    const errorClass = this.progress().errorClass;
    return errorClass ? ERROR_CLASS_TEXT[errorClass] : null;
  });

  protected readonly reportNotice = REPORT_NOTICE;
  protected readonly reportUrl = computed(() => reportUrl(this.runId()));
  private readonly supportEmail = signal<string | null>(null);
  protected readonly mailto = computed(() =>
    mailtoLink(this.supportEmail(), {
      scenarioId: this.scenarioId(),
      runId: this.runId(),
      packageVersion: this.packageVersion(),
      errorClass: this.progress().errorClass,
      errorMessage: this.progress().errorMessage,
    }),
  );

  protected readonly pendingObjects = computed(() => openObjects(this.progress().objects));
  protected readonly undoPossible = computed(
    () => this.mode() === 'run' && isFinished(this.progress().status) && this.pendingObjects().length > 0,
  );

  protected startUndo(): void {
    this.undoError.set(null);
    this.service.startUndo(this.runId()).subscribe({
      next: (run) => this.undoStarted.emit(run),
      error: () => this.undoError.set('Der Undo konnte nicht gestartet werden.'),
    });
  }

  protected discard(): void {
    this.undoError.set(null);
    this.discardQuestion.set(false);
    this.service.discardUndo(this.runId()).subscribe({
      next: () => {
        this.loadRunLog();
        this.undoDiscarded.emit();
      },
      error: () => this.undoError.set('Die Einträge konnten nicht verworfen werden.'),
    });
  }

  /** The run log knows the state per object, the live stream only the registration. */
  private loadRunLog(): void {
    const id = this.runId();
    this.service.runLog(id).subscribe({
      next: (entries) => {
        if (id === this.runId()) {
          this.progress.update((v) => ({ ...v, objects: fromRunLog(entries) }));
        }
      },
      error: () => undefined,
    });
  }

  constructor() {
    effect((onCleanup) => {
      const id = this.runId();
      untracked(() => {
        this.progress.set(INITIAL_PROGRESS);
        this.connectionError.set(false);
        this.supportEmail.set(null);
        this.undoError.set(null);
        this.discardQuestion.set(false);
      });
      const subscriber = this.service.events(id).subscribe({
        next: (event) => {
          this.progress.update((v) => applyEvent(v, event));
          if (event.type === 'status' && isFinished(this.progress().status)) {
            if (this.progress().status === 'failed') {
              this.service.supportEmail().subscribe({ next: (m) => this.supportEmail.set(m), error: () => undefined });
            }
            if (this.mode() === 'run') {
              this.loadRunLog();
            }
            this.finished.emit();
          }
        },
        error: () => {
          this.connectionError.set(true);
          this.finished.emit();
        },
      });
      onCleanup(() => subscriber.unsubscribe());
    });
  }
}
