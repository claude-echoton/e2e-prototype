import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { PaketInfo, Szenario } from './szenario';

@Injectable({ providedIn: 'root' })
export class SzenarioService {
  private readonly http = inject(HttpClient);

  laden(): Observable<Szenario[]> {
    return this.http.get<Szenario[]>('/api/scenarios');
  }

  paket(): Observable<PaketInfo> {
    return this.http.get<PaketInfo>('/api/package');
  }
}
