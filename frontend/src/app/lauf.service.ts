import { HttpClient } from '@angular/common/http';
import { inject, Injectable, InjectionToken } from '@angular/core';
import { map, Observable } from 'rxjs';
import { istBeendet, Lauf, LaufEreignis, LaufStatus, OffenerUndo, ProtokollEintrag, Warteschlange } from './lauf';

/** Erzeugt die EventSource, austauschbar für Tests. */
export const EVENT_SOURCE_FACTORY = new InjectionToken<(url: string) => EventSource>('EVENT_SOURCE_FACTORY', {
  providedIn: 'root',
  factory: () => (url) => new EventSource(url),
});

const EREIGNIS_TYPEN = ['status', 'schritt', 'log', 'undo', 'undo-ergebnis', 'ergebnis'];

@Injectable({ providedIn: 'root' })
export class LaufService {
  private readonly http = inject(HttpClient);
  private readonly eventSource = inject(EVENT_SOURCE_FACTORY);

  letzte(): Observable<Lauf[]> {
    return this.http.get<Lauf[]>('/api/laeufe/letzte');
  }

  warteschlange(): Observable<Warteschlange> {
    return this.http.get<Warteschlange>('/api/laeufe/warteschlange');
  }

  abbrechen(id: string): Observable<void> {
    return this.http.post<void>(`/api/laeufe/${encodeURIComponent(id)}/abbruch`, null);
  }

  historie(): Observable<Lauf[]> {
    return this.http.get<Lauf[]>('/api/laeufe/historie');
  }

  /** Support-Adresse für den mailto-Link, `null` wenn nicht konfiguriert. */
  supportEmail(): Observable<string | null> {
    return this.http.get<{ supportEmail: string | null }>('/api/konfiguration').pipe(map((k) => k.supportEmail ?? null));
  }

  protokoll(id: string): Observable<ProtokollEintrag[]> {
    return this.http.get<ProtokollEintrag[]>(`/api/laeufe/${encodeURIComponent(id)}/protokoll`);
  }

  offeneUndo(): Observable<OffenerUndo[]> {
    return this.http.get<OffenerUndo[]>('/api/laeufe/offene-undo');
  }

  /** Startet den Undo-Lauf für das Protokoll des Laufs. Liefert den neuen Undo-Lauf. */
  undoStarten(id: string): Observable<Lauf> {
    return this.http.post<Lauf>(`/api/laeufe/${encodeURIComponent(id)}/undo`, null);
  }

  /** Verwirft die offenen Einträge bewusst, die Objekte bleiben in der Umgebung. */
  undoVerwerfen(id: string): Observable<{ verworfen: number }> {
    return this.http.post<{ verworfen: number }>(`/api/laeufe/${encodeURIComponent(id)}/undo/verwerfen`, null);
  }

  starten(szenarioId: string, name?: string, datenModus = false, bestaetigt = false): Observable<Lauf> {
    const wer = name?.trim();
    return this.http.post<Lauf>('/api/laeufe', {
      szenarioId,
      ...(wer ? { name: wer } : {}),
      ...(datenModus ? { datenModus } : {}),
      ...(bestaetigt ? { bestaetigt } : {}),
    });
  }

  /** Nach dem Endstatus wird die EventSource geschlossen, sonst öffnet der Browser sie erneut und spielt alles nochmal ab. */
  ereignisse(id: string): Observable<LaufEreignis> {
    return new Observable<LaufEreignis>((abo) => {
      const quelle = this.eventSource(`/api/laeufe/${encodeURIComponent(id)}/ereignisse`);
      const beenden = () => quelle.close();
      for (const typ of EREIGNIS_TYPEN) {
        quelle.addEventListener(typ, (e) => {
          let daten: Record<string, unknown>;
          try {
            daten = JSON.parse((e as MessageEvent<string>).data) as Record<string, unknown>;
          } catch {
            beenden();
            abo.error(new Error('Ungültiges Ereignis im Live-Strom'));
            return;
          }
          abo.next({ typ, daten });
          if (typ === 'status' && istBeendet(daten['status'] as LaufStatus)) {
            beenden();
            abo.complete();
          }
        });
      }
      quelle.onerror = () => {
        beenden();
        abo.error(new Error('Verbindung zum Live-Strom abgebrochen'));
      };
      return beenden;
    });
  }
}
