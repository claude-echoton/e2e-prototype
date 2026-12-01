import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatTabsModule } from '@angular/material/tabs';
import { MatToolbarModule } from '@angular/material/toolbar';
import { catchError, map, of, startWith, switchMap, timer } from 'rxjs';
import { ConfirmStartDialog } from './confirm-start-dialog';
import { RunHistory } from './history';
import { TreeNodes } from './tree-nodes';
import { fromRunLog, ObjectView, openObjects, Run, OpenUndo, RunQueue, STATUS_TEXT } from './run';
import { RunService } from './run.service';
import { RunView } from './run-view';
import { buildTree, REVERSIBILITY_TEXT, smokeScenarios, Scenario, PackageInfo } from './scenario';
import { ScenarioService } from './scenario.service';

/** Tab order of the main tab group; keep in sync with the `mat-tab` order in app.html. */
const Tab = { Scenarios: 0, OpenUndo: 1, Queue: 2, History: 3, Notices: 4 } as const;

/** Identifies a list of package notices; an acknowledgement is only valid for the list it was given for. */
function fingerprintOf(warnings: string[]): string {
  return JSON.stringify(warnings);
}

@Component({
  imports: [
    DatePipe,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatTabsModule,
    MatToolbarModule,
    RunHistory,
    TreeNodes,
    RunView,
  ],
  selector: 'app-root',
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App {
  static readonly ACK_KEY = 'basis.acknowledgedWarnings';

  private readonly service = inject(ScenarioService);
  private readonly runService = inject(RunService);
  private readonly dialog = inject(MatDialog);

  protected readonly selected = signal<Scenario | undefined>(undefined);
  protected readonly runs = signal<Record<string, Run>>({});
  protected readonly activeRun = signal<Run | undefined>(undefined);
  protected readonly startError = signal(false);
  protected readonly queue = signal<RunQueue>({ current: null, waiting: [] });
  protected readonly abortError = signal(false);
  protected readonly history = signal<Run[]>([]);
  protected readonly name = signal('');
  protected readonly statusText = STATUS_TEXT;
  protected readonly tab = signal<number>(Tab.Scenarios);
  protected readonly reversibilityText = REVERSIBILITY_TEXT;
  protected readonly openUndo = signal<OpenUndo[]>([]);
  protected readonly discardFor = signal<string | undefined>(undefined);
  protected readonly discardError = signal(false);
  protected readonly undoStartError = signal(false);
  /** Open objects per run ID, taken from the run logs of the open undo entries. */
  private readonly openObjectsByRun = signal<Record<string, ObjectView[]>>({});

  /** If the request fails, the notices stay empty. */
  protected readonly packageInfo = toSignal(
    this.service.packageInfo().pipe(catchError(() => of(undefined as PackageInfo | undefined))),
    { initialValue: undefined as PackageInfo | undefined },
  );
  protected readonly packageWarnings = computed(() => this.packageInfo()?.warnings ?? []);

  /** The acknowledgement applies to exactly this list of notices; a changed list shows the bar again. */
  private readonly acknowledged = signal(readAcknowledged());
  protected readonly warningsFingerprint = computed(() => fingerprintOf(this.packageWarnings()));
  protected readonly unacknowledged = computed(() =>
    this.packageWarnings().length > 0 && this.acknowledged() !== this.warningsFingerprint() ? this.packageWarnings().length : 0,
  );

  protected acknowledgeWarnings(): void {
    const key = this.warningsFingerprint();
    this.acknowledged.set(key);
    try {
      localStorage.setItem(App.ACK_KEY, key);
    } catch {
      // Without storage the acknowledgement only applies until reload.
    }
  }

  private readonly state = toSignal(
    this.service.load().pipe(
      map((scenarios) => ({ scenarios, error: false })),
      catchError(() => of({ scenarios: [] as Scenario[], error: true })),
      startWith(undefined),
    ),
  );

  protected readonly loading = computed(() => this.state() === undefined);
  protected readonly error = computed(() => this.state()?.error ?? false);
  protected readonly tree = computed(() => buildTree(this.state()?.scenarios ?? []));
  protected readonly smoke = computed(() => smokeScenarios(this.state()?.scenarios ?? []).filter((s) => s.available));
  protected readonly titles = computed(
    () => new Map((this.state()?.scenarios ?? []).map((s) => [s.id, s.title] as const)),
  );
  protected readonly queueCount = computed(() => {
    const q = this.queue();
    return (q.current ? 1 : 0) + q.waiting.length;
  });
  protected readonly busy = computed(() => this.queueCount() > 0);

  constructor() {
    this.loadRuns();
    this.loadHistory();
    this.loadOpenUndo();
    timer(0, 3000)
      .pipe(
        switchMap(() => this.runService.queue().pipe(catchError(() => of(undefined)))),
        takeUntilDestroyed(),
      )
      .subscribe((q) => q && this.applyQueue(q));
  }

  protected scenarioOf(run: Run): Scenario | undefined {
    return this.state()?.scenarios.find((s) => s.id === run.scenarioId);
  }

  /** Shows an earlier run so that its undo can be started there. */
  protected show(scenario: Scenario, run: Run): void {
    this.selected.set(scenario);
    this.activeRun.set(run);
    this.tab.set(Tab.Scenarios);
  }

  protected openObjectsOf(run: Run): ObjectView[] {
    return this.openObjectsByRun()[run.id] ?? [];
  }

  /** Starts the undo for an earlier run and shows the new undo run. */
  protected startUndo(scenario: Scenario, run: Run): void {
    this.undoStartError.set(false);
    this.runService.startUndo(run.id).subscribe({
      next: (undo) => {
        this.selected.set(scenario);
        this.tab.set(Tab.Scenarios);
        this.undoStarted(undo);
      },
      error: () => this.undoStartError.set(true),
    });
  }

  protected undoStarted(undo: Run): void {
    this.activeRun.set(undo);
    this.loadQueue();
  }

  protected discard(run: Run): void {
    this.discardFor.set(undefined);
    this.discardError.set(false);
    this.runService.discardUndo(run.id).subscribe({
      next: () => this.loadOpenUndo(),
      error: () => {
        this.discardError.set(true);
        this.loadOpenUndo();
      },
    });
  }

  protected loadOpenUndo(): void {
    this.runService.openUndo().subscribe({
      next: (list) => {
        this.openUndo.set(list);
        this.loadOpenObjects(list);
      },
      error: () => undefined,
    });
  }

  private loadOpenObjects(list: OpenUndo[]): void {
    for (const { run } of list) {
      this.runService.runLog(run.id).subscribe({
        next: (entries) => this.openObjectsByRun.update((m) => ({ ...m, [run.id]: openObjects(fromRunLog(entries)) })),
        error: () => undefined,
      });
    }
  }

  protected titleOf(run: Run): string {
    return this.titles().get(run.scenarioId) ?? run.scenarioId;
  }

  protected abort(run: Run): void {
    this.abortError.set(false);
    this.runService.abort(run.id).subscribe({
      next: () => this.refresh(),
      error: () => {
        this.abortError.set(true);
        this.refresh();
      },
    });
  }

  private refresh(): void {
    this.loadQueue();
    this.loadRuns();
    this.loadHistory();
    this.loadOpenUndo();
  }

  private loadHistory(): void {
    this.runService.history().subscribe({
      next: (list) => this.history.set(list),
      error: () => undefined,
    });
  }

  protected loadQueue(): void {
    this.runService.queue().subscribe({
      next: (q) => this.applyQueue(q),
      error: () => undefined,
    });
  }

  /** A run that disappears from the queue has finished, so the tree's status list is refreshed. */
  private applyQueue(q: RunQueue): void {
    const ids = (snapshot: RunQueue) => [snapshot.current, ...snapshot.waiting].flatMap((r) => (r ? [r.id] : []));
    const incomingIds = new Set(ids(q));
    if (ids(this.queue()).some((id) => !incomingIds.has(id))) {
      this.loadRuns();
      this.loadHistory();
    }
    this.queue.set(q);
  }

  protected start(scenario: Scenario, dataMode = false): void {
    this.selected.set(scenario);
    this.tab.set(Tab.Scenarios);
    this.startError.set(false);
    if (scenario.reversibility === 'none') {
      this.dialog
        .open<ConfirmStartDialog, undefined, boolean>(ConfirmStartDialog, { role: 'alertdialog', autoFocus: 'first-tabbable' })
        .afterClosed()
        .subscribe((confirmed) => confirmed && this.launch(scenario, dataMode, true));
      return;
    }
    this.launch(scenario, dataMode, false);
  }

  private launch(scenario: Scenario, dataMode: boolean, confirmed: boolean): void {
    this.runService.start(scenario.id, this.name(), dataMode, confirmed).subscribe({
      next: (run) => {
        this.loadHistory();
        this.activeRun.set(run);
        this.runs.update((l) => ({ ...l, [run.scenarioId]: run }));
        this.loadQueue();
      },
      error: () => this.startError.set(true),
    });
  }

  protected runFinished(): void {
    this.refresh();
  }

  protected loadRuns(): void {
    this.runService.latest().subscribe({
      next: (list) =>
        this.runs.update((current) => {
          const updated = { ...current };
          for (const run of list) {
            const existing = updated[run.scenarioId];
            if (!existing || existing.createdAt <= run.createdAt) {
              updated[run.scenarioId] = run;
            }
          }
          return updated;
        }),
      error: () => undefined,
    });
  }
}

function readAcknowledged(): string | null {
  try {
    return localStorage.getItem(App.ACK_KEY);
  } catch {
    return null;
  }
}
