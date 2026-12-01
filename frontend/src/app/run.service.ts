import { HttpClient } from '@angular/common/http';
import { inject, Injectable, InjectionToken } from '@angular/core';
import { map, Observable } from 'rxjs';
import { isFinished, Run, RunEvent, RunStatus, OpenUndo, RunLogEntry, RunQueue } from './run';

/** Creates the EventSource; replaceable in tests. */
export const EVENT_SOURCE_FACTORY = new InjectionToken<(url: string) => EventSource>('EVENT_SOURCE_FACTORY', {
  providedIn: 'root',
  factory: () => (url) => new EventSource(url),
});

const EVENT_TYPES = ['status', 'step', 'log', 'undo', 'undo-result', 'result'];

@Injectable({ providedIn: 'root' })
export class RunService {
  private readonly http = inject(HttpClient);
  private readonly eventSource = inject(EVENT_SOURCE_FACTORY);

  latest(): Observable<Run[]> {
    return this.http.get<Run[]>('/api/runs/latest');
  }

  queue(): Observable<RunQueue> {
    return this.http.get<RunQueue>('/api/runs/queue');
  }

  abort(id: string): Observable<void> {
    return this.http.post<void>(`/api/runs/${encodeURIComponent(id)}/abort`, null);
  }

  history(): Observable<Run[]> {
    return this.http.get<Run[]>('/api/runs/history');
  }

  /** Support address for the mailto link, `null` if not configured. */
  supportEmail(): Observable<string | null> {
    return this.http.get<{ supportEmail: string | null }>('/api/config').pipe(map((config) => config.supportEmail ?? null));
  }

  runLog(id: string): Observable<RunLogEntry[]> {
    return this.http.get<RunLogEntry[]>(`/api/runs/${encodeURIComponent(id)}/run-log`);
  }

  openUndo(): Observable<OpenUndo[]> {
    return this.http.get<OpenUndo[]>('/api/runs/open-undo');
  }

  /** Starts an undo run that reverts the objects recorded in this run's log. Returns the new undo run. */
  startUndo(id: string): Observable<Run> {
    return this.http.post<Run>(`/api/runs/${encodeURIComponent(id)}/undo`, null);
  }

  /** Deliberately discards the open entries; the objects stay in the environment. */
  discardUndo(id: string): Observable<{ discarded: number }> {
    return this.http.post<{ discarded: number }>(`/api/runs/${encodeURIComponent(id)}/undo/discard`, null);
  }

  start(scenarioId: string, name?: string, dataMode = false, confirmed = false): Observable<Run> {
    const trimmedName = name?.trim();
    return this.http.post<Run>('/api/runs', {
      scenarioId,
      ...(trimmedName ? { name: trimmedName } : {}),
      ...(dataMode ? { dataMode } : {}),
      ...(confirmed ? { confirmed } : {}),
    });
  }

  /** Closes the EventSource after the final status; otherwise the browser reconnects and replays all events. */
  events(id: string): Observable<RunEvent> {
    return new Observable<RunEvent>((subscriber) => {
      const source = this.eventSource(`/api/runs/${encodeURIComponent(id)}/events`);
      const close = () => source.close();
      for (const type of EVENT_TYPES) {
        source.addEventListener(type, (e) => {
          let data: Record<string, unknown>;
          try {
            data = JSON.parse((e as MessageEvent<string>).data) as Record<string, unknown>;
          } catch {
            close();
            subscriber.error(new Error('Invalid event in live stream'));
            return;
          }
          subscriber.next({ type, data });
          if (type === 'status' && isFinished(data['status'] as RunStatus)) {
            close();
            subscriber.complete();
          }
        });
      }
      source.onerror = () => {
        close();
        subscriber.error(new Error('Connection to live stream lost'));
      };
      return close;
    });
  }
}
