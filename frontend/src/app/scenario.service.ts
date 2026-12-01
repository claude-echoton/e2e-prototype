import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { PackageInfo, Scenario } from './scenario';

@Injectable({ providedIn: 'root' })
export class ScenarioService {
  private readonly http = inject(HttpClient);

  load(): Observable<Scenario[]> {
    return this.http.get<Scenario[]>('/api/scenarios');
  }

  packageInfo(): Observable<PackageInfo> {
    return this.http.get<PackageInfo>('/api/package');
  }
}
