import { describe, it, expect, beforeEach, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';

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
  },
  Marker: class {
    setLngLat() {
      return this;
    }
    addTo() {
      return this;
    }
    remove() {}
  },
  NavigationControl: class {},
  LngLatBounds: class {
    extend() {
      return this;
    }
  },
  setWorkerUrl: () => undefined,
  GeoJSONSource: class {},
}));

import { RouteEditorComponent } from './route-editor.component';

describe('RouteEditorComponent', () => {
  beforeEach(async () => {
    globalThis.ResizeObserver = class {
      observe(): void {}
      unobserve(): void {}
      disconnect(): void {}
    } as unknown as typeof ResizeObserver;

    await TestBed.configureTestingModule({
      imports: [RouteEditorComponent],
    }).compileComponents();
  });

  it('Reste grisé tant que le point de rendez-vous manque.', () => {
    const fixture = TestBed.createComponent(RouteEditorComponent);
    fixture.componentRef.setInput('locked', true);
    fixture.detectChanges();

    const root = fixture.nativeElement as HTMLElement;
    expect(root.querySelector('.map-wrap.locked')).toBeTruthy();
    expect(root.textContent).toContain('Choisissez d’abord un point de rendez-vous');
    expect(root.textContent).toContain('0 point');
  });

  it('Place le rendez-vous comme premier point dès qu’il est choisi.', () => {
    const fixture = TestBed.createComponent(RouteEditorComponent);
    fixture.componentRef.setInput('locked', true);
    fixture.detectChanges();

    fixture.componentRef.setInput('locked', false);
    fixture.componentRef.setInput('startPoint', { lat: 45.75, lng: 4.85 });
    fixture.detectChanges();

    const root = fixture.nativeElement as HTMLElement;
    expect(root.querySelector('.map-wrap.locked')).toBeNull();
    expect(root.textContent).toContain('1 point');
    expect(root.textContent).toContain('Le point de rendez-vous est le départ');
  });
});
