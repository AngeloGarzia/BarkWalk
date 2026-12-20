import { describe, it, expect, beforeEach, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withXhr } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ActivatedRoute } from '@angular/router';
import { PaymentCancelComponent } from './payment-cancel.component';

describe('PaymentCancelComponent', () => {
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaymentCancelComponent],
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

  it('propose de réessayer et de revenir à la balade.', () => {
    const fixture = TestBed.createComponent(PaymentCancelComponent);
    fixture.detectChanges();
    httpMock.expectOne('/api/bookings/42').flush({ id: 42, walkId: 9, status: 'PENDING_PAYMENT' });
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Réessayer');
    expect(text).toContain('Revenir à la balade');
  });

  it('relance le checkout sans double clic.', () => {
    const fixture = TestBed.createComponent(PaymentCancelComponent);
    const redirect = vi.spyOn(fixture.componentInstance, 'redirect').mockImplementation(() => undefined);
    fixture.detectChanges();
    httpMock.expectOne('/api/bookings/42').flush({ id: 42, walkId: 9, status: 'PENDING_PAYMENT' });
    fixture.detectChanges();
    const button = (fixture.nativeElement as HTMLElement).querySelector('button') as HTMLButtonElement;
    button.click();
    fixture.detectChanges();
    expect(button.disabled).toBe(true);
    button.click();
    httpMock.expectOne('/api/bookings/42/checkout').flush({ url: 'https://checkout.stripe.test/retry' });
    expect(redirect).toHaveBeenCalledWith('https://checkout.stripe.test/retry');
  });
});

describe('PaymentCancelComponent adhésion', () => {
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PaymentCancelComponent],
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

  it('propose de réessayer l’adhésion ou de revenir au profil.', () => {
    const fixture = TestBed.createComponent(PaymentCancelComponent);
    fixture.detectChanges();
    httpMock.expectOne('/api/memberships/11').flush({ id: 11, planId: 3 });
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Réessayer');
    expect(text).toContain('Revenir au profil');
  });

  it('relance le checkout d’adhésion sans double clic.', () => {
    const fixture = TestBed.createComponent(PaymentCancelComponent);
    const redirect = vi.spyOn(fixture.componentInstance, 'redirect').mockImplementation(() => undefined);
    fixture.detectChanges();
    httpMock.expectOne('/api/memberships/11').flush({ id: 11, planId: 3 });
    fixture.detectChanges();
    const button = (fixture.nativeElement as HTMLElement).querySelector('button') as HTMLButtonElement;
    button.click();
    fixture.detectChanges();
    expect(button.disabled).toBe(true);
    button.click();
    const req = httpMock.expectOne('/api/memberships/checkout');
    expect(req.request.body).toEqual({ planId: 3 });
    req.flush({ url: 'https://checkout.stripe.test/member-retry' });
    expect(redirect).toHaveBeenCalledWith('https://checkout.stripe.test/member-retry');
  });
});
