// Catalogue de races officielles FCI via l’API BarkWalk (proxy Dog API).
import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of, shareReplay } from 'rxjs';

const EXTRA_BREEDS = ['Croisé / Mixte', 'Race inconnue'];

@Injectable({ providedIn: 'root' })
export class BreedService {
  private readonly http = inject(HttpClient);

  private readonly breeds$: Observable<string[]> = this.http.get<string[]>('/api/breeds').pipe(
    map((names) => {
      const cleaned = (names ?? []).map((name) => name.trim()).filter((name) => !!name);
      return cleaned.length ? cleaned : [...EXTRA_BREEDS];
    }),
    catchError(() => of([...EXTRA_BREEDS])),
    shareReplay({ bufferSize: 1, refCount: false }),
  );

  listBreeds(): Observable<string[]> {
    return this.breeds$;
  }
}
