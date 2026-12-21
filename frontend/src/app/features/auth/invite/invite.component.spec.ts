import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it } from 'vitest';
import { InviteComponent } from './invite.component';

describe('InviteComponent', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [InviteComponent],
      providers: [
        provideHttpClient(withXhr()),
        provideHttpClientTesting(),
        provideRouter([]),
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  it('signale un lien incomplet sans jeton', () => {
    const fixture = TestBed.createComponent(InviteComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('incomplet');
    http.expectNone('/api/auth/invitations');
  });
});
