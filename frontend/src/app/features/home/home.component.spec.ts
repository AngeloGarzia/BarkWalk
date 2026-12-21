import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthService } from '../../core/auth.service';
import { HomeComponent } from './home.component';

vi.mock('maplibre-gl', () => ({
  Map: class {
    addControl() {}
    on() {}
    once() {}
    remove() {}
    resize() {}
    getCanvas() {
      return { style: {} };
    }
  },
  NavigationControl: class {},
  Marker: class {
    setLngLat() {
      return this;
    }
    addTo() {
      return this;
    }
    remove() {}
  },
  Popup: class {},
  setWorkerUrl: () => undefined,
}));

describe('HomeComponent', () => {
  beforeEach(() => {
    globalThis.ResizeObserver = class {
      observe() {}
      disconnect() {}
      unobserve() {}
    } as unknown as typeof ResizeObserver;
    TestBed.configureTestingModule({
      imports: [HomeComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(withXhr()),
        provideHttpClientTesting(),
        {
          provide: AuthService,
          useValue: {
            isLoggedIn: () => false,
            loggedIn: () => false,
            roles: () => [],
          },
        },
      ],
    });
  });

  // Instancie la page d’accueil.
  it('crée le composant', () => {
    const fixture = TestBed.createComponent(HomeComponent);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('Affiche le hero mockup avec le logo et le salut.', () => {
    const fixture = TestBed.createComponent(HomeComponent);
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('BARK');
    expect(text).toContain('WALK');
    expect(text).toContain('Bienvenue');
    expect(fixture.nativeElement.querySelector('.hero')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('.type-chip.active')?.textContent).toContain('Tout');
    expect(text).toContain('Encadrées');
    expect(text).toContain('Indépendants');
  });
});

describe('HomeComponent connecté', () => {
  beforeEach(() => {
    globalThis.ResizeObserver = class {
      observe() {}
      disconnect() {}
      unobserve() {}
    } as unknown as typeof ResizeObserver;
    TestBed.configureTestingModule({
      imports: [HomeComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(withXhr()),
        provideHttpClientTesting(),
        {
          provide: AuthService,
          useValue: {
            isLoggedIn: () => true,
            loggedIn: () => true,
            roles: () => ['USER', 'ADMIN'],
          },
        },
      ],
    });
  });

  it('Affiche la pastille selon le rôle connecté.', () => {
    const fixture = TestBed.createComponent(HomeComponent);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/me/profile').flush({
      firstName: 'Camille',
      lastName: 'Martin',
      roles: ['USER', 'ADMIN'],
    });
    http.match(() => true).forEach((req) => req.flush([]));
    fixture.detectChanges();
    const pill = fixture.nativeElement.querySelector('.member-pill') as HTMLElement;
    expect(pill.textContent).toContain('Admin');
    expect(pill.getAttribute('data-role')).toBe('ADMIN');
  });
});
