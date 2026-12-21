import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withXhr } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { signal } from '@angular/core';

// CommunityWalkModal intègre MeetingPointMapPickerComponent et RouteEditorComponent
// qui utilisent tous deux MapLibre.
vi.mock('maplibre-gl', () => ({
  Map: class {
    on() {
      return this;
    }
    off() {
      return this;
    }
    once(_e: string, cb: () => void) {
      cb();
    }
    addControl() {}
    addSource() {}
    addLayer() {}
    getSource() {
      return { setData() {} };
    }
    remove() {}
    resize() {}
    flyTo() {}
    fitBounds() {}
    getZoom() {
      return 13;
    }
    easeTo() {}
  },
  Marker: class {
    setLngLat() {
      return this;
    }
    setPopup() {
      return this;
    }
    addTo() {
      return this;
    }
    remove() {}
    getElement() {
      return document.createElement('div');
    }
    getLngLat() {
      return { lng: 2.3, lat: 48.8 };
    }
    on() {
      return this;
    }
  },
  NavigationControl: class {},
  Popup: class {
    setHTML() {
      return this;
    }
    setLngLat() {
      return this;
    }
  },
  LngLatBounds: class {
    extend() {
      return this;
    }
  },
  setWorkerUrl: () => undefined,
  GeoJSONSource: class {},
}));

import { CommunityWalkModalComponent } from './community-walk-modal.component';
import { AuthService } from '../../core/auth.service';

const authStub = {
  isLoggedIn: vi.fn().mockReturnValue(true),
  isAdmin: vi.fn().mockReturnValue(false),
  hasRole: vi.fn().mockReturnValue(false),
  getToken: vi.fn().mockReturnValue(null),
  getRefreshToken: vi.fn().mockReturnValue(null),
  loggedIn: signal(true),
  roles: signal<string[]>(['COMMUNITY_ORG']),
  userId: signal<number | null>(1),
  login: vi.fn(),
  logout: vi.fn(),
  register: vi.fn(),
  refreshSession: vi.fn(),
  ensureFreshAccessToken: vi.fn(),
  accessTokenTtlMs: vi.fn().mockReturnValue(null),
  isAccessExpiringSoon: vi.fn().mockReturnValue(true),
};

describe('CommunityWalkModalComponent', () => {
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    globalThis.ResizeObserver = class {
      observe(): void {}
      unobserve(): void {}
      disconnect(): void {}
    } as unknown as typeof ResizeObserver;

    await TestBed.configureTestingModule({
      imports: [CommunityWalkModalComponent],
      providers: [
        provideHttpClient(withXhr()),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: authStub },
      ],
    }).compileComponents();
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.match(() => true).forEach((r) => r.flush([]));
  });

  // Vérifie la création de la modale de balade communautaire.
  it('Se crée sans erreur avec une ville fournie.', () => {
    const fixture = TestBed.createComponent(CommunityWalkModalComponent);
    fixture.componentInstance.city = {
      id: 1,
      name: 'Lyon',
      postalCode: '69001',
      lat: 45.75,
      lng: 4.85,
    };
    fixture.componentInstance.walk = null;
    expect(fixture.componentInstance).toBeTruthy();
  });

  // Le formulaire est invalide à l'initialisation (titre requis).
  it("Formulaire invalide à l'initialisation (titre manquant).", () => {
    const fixture = TestBed.createComponent(CommunityWalkModalComponent);
    fixture.componentInstance.city = {
      id: 1,
      name: 'Lyon',
      postalCode: '69001',
      lat: 45.75,
      lng: 4.85,
    };
    fixture.componentInstance.walk = null;
    httpMock.match('/api/meeting-points').forEach((r) => r.flush([]));
    const comp = fixture.componentInstance as any;
    expect(comp.form.invalid).toBe(true);
  });

  it('Garde la carte parcours grisée sans point de rendez-vous.', () => {
    const fixture = TestBed.createComponent(CommunityWalkModalComponent);
    fixture.componentInstance.city = {
      id: 1,
      name: 'Lyon',
      postalCode: '69001',
      lat: 45.75,
      lng: 4.85,
    };
    fixture.componentInstance.walk = null;
    fixture.detectChanges();
    httpMock.expectOne('/api/meeting-points?cityId=1').flush([
      { id: 11, cityId: 1, name: 'Parc', address: 'Lyon', lat: 45.76, lng: 4.84 },
      { id: 12, cityId: 1, name: 'Berges', address: 'Lyon', lat: 45.77, lng: 4.83 },
    ]);
    fixture.detectChanges();

    const root = fixture.nativeElement as HTMLElement;
    expect(root.querySelector('.map-wrap.locked')).toBeTruthy();
    expect(root.textContent).toContain('Choisissez d’abord un point de rendez-vous');
  });

  it('Débloque le parcours et pose le rendez-vous comme départ.', () => {
    const fixture = TestBed.createComponent(CommunityWalkModalComponent);
    fixture.componentInstance.city = {
      id: 1,
      name: 'Lyon',
      postalCode: '69001',
      lat: 45.75,
      lng: 4.85,
    };
    fixture.componentInstance.walk = null;
    fixture.detectChanges();
    httpMock.expectOne('/api/meeting-points?cityId=1').flush([
      { id: 11, cityId: 1, name: 'Parc', address: 'Lyon', lat: 45.76, lng: 4.84 },
      { id: 12, cityId: 1, name: 'Berges', address: 'Lyon', lat: 45.77, lng: 4.83 },
    ]);
    fixture.detectChanges();

    (fixture.componentInstance as any).onMeetingPointPicked(11);
    fixture.detectChanges();

    const root = fixture.nativeElement as HTMLElement;
    expect(root.querySelector('.map-wrap.locked')).toBeNull();
    expect(root.textContent).toContain('1 point');
    expect((fixture.componentInstance as any).routeStartPoint()).toEqual({
      lat: 45.76,
      lng: 4.84,
    });
  });
});
