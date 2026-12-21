import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { BreedService } from './breed.service';

describe('BreedService', () => {
  let service: BreedService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withXhr()), provideHttpClientTesting()],
    });
    service = TestBed.inject(BreedService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('charge le catalogue officiel des races', () => {
    let names: string[] = [];
    service.listBreeds().subscribe((list) => (names = list));
    const req = http.expectOne('/api/breeds');
    req.flush(['Beagle', 'Croisé / Mixte']);
    expect(names).toContain('Beagle');
    expect(names).toContain('Croisé / Mixte');
  });

  it('retombe sur les races locales en erreur', () => {
    let names: string[] = [];
    service.listBreeds().subscribe((list) => (names = list));
    http.expectOne('/api/breeds').flush('err', {
      status: 500,
      statusText: 'Error',
    });
    expect(names).toEqual(['Croisé / Mixte', 'Race inconnue']);
  });
});
