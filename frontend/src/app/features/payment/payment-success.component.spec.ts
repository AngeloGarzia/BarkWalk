import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withXhr } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ActivatedRoute } from '@angular/router';
import { PaymentSuccessComponent } from './payment-success.component';

describe('PaymentSuccessComponent', () => {
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    vi.useFakeTimers();
    await TestBed.configureTestingModule({
      imports: [PaymentSuccessComponent],
      providers: [
        provideHttpClient(withXhr()),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { queryParamMap: { get: (key: string) => (key === 'booking' ? '42' : null) } } },
        },
      ],
    }).compileComponents();
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    httpMock.verify();
  });

  it('affiche Paiement reçu quand la réservation est confirmée.', () => {
    const fixture = TestBed.createComponent(PaymentSuccessComponent);
    fixture.detectChanges();
    httpMock.expectOne('/api/bookings/42').flush({ id: 42, status: 'CONFIRMED', walkId: 1 });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Paiement reçu');
  });

  it('affiche Paiement en cours de validation après 30 secondes.', () => {
    const fixture = TestBed.createComponent(PaymentSuccessComponent);
    fixture.detectChanges();
    httpMock.expectOne('/api/bookings/42').flush({ id: 42, status: 'PENDING_PAYMENT', walkId: 1 });
    vi.advanceTimersByTime(30000);
    fixture.detectChanges();
    httpMock.match('/api/bookings/42').forEach((req) =>
      req.flush({ id: 42, status: 'PENDING_PAYMENT', walkId: 1 }),
    );
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Paiement en cours de validation');
  });
});

describe('PaymentSuccessComponent adhésion', () => {
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    vi.useFakeTimers();
    await TestBed.configureTestingModule({
      imports: [PaymentSuccessComponent],
      providers: [
        provideHttpClient(withXhr()),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { queryParamMap: { get: (key: string) => (key === 'membership' ? '11' : null) } } },
        },
      ],
    }).compileComponents();
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    httpMock.verify();
  });

  it('affiche Paiement reçu quand l’adhésion est active.', () => {
    const fixture = TestBed.createComponent(PaymentSuccessComponent);
    fixture.detectChanges();
    httpMock.expectOne('/api/memberships/11').flush({ id: 11, status: 'ACTIVE', planId: 3 });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Paiement reçu');
  });
});
