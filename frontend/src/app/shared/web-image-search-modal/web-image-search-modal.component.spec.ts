import { describe, it, expect, beforeEach, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { WebImageSearchModalComponent } from './web-image-search-modal.component';
import { AuthService } from '../../core/auth.service';
import { of } from 'rxjs';

const authStub = {
  isLoggedIn: vi.fn().mockReturnValue(true),
  isAdmin: vi.fn().mockReturnValue(false),
  hasRole: vi.fn().mockReturnValue(false),
  getToken: vi.fn().mockReturnValue(null),
  getRefreshToken: vi.fn().mockReturnValue(null),
  loggedIn: signal(true),
  roles: signal<string[]>([]),
  userId: signal<number | null>(1),
  login: vi.fn(),
  logout: vi.fn(),
  register: vi.fn(),
  refreshSession: vi.fn(),
  ensureFreshAccessToken: vi.fn().mockReturnValue(of(true)),
  accessTokenTtlMs: vi.fn().mockReturnValue(null),
  isAccessExpiringSoon: vi.fn().mockReturnValue(true),
};

describe('WebImageSearchModalComponent', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [WebImageSearchModalComponent],
      providers: [
        provideHttpClient(withXhr()),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: authStub },
      ],
    }).compileComponents();
  });

  // La modale lance une recherche avec la requête initiale.
  it('Recherche les images à l’ouverture.', () => {
    const fixture = TestBed.createComponent(WebImageSearchModalComponent);
    fixture.componentInstance.importUrl = '/api/walks/1/photos/from-web';
    fixture.componentInstance.initialQuery = 'parc chiens';
    fixture.detectChanges();

    const http = TestBed.inject(HttpTestingController);
    const req = http.expectOne((r) => r.url === '/api/web-images' && r.params.get('q') === 'parc chiens');
    req.flush([
      {
        pageTitle: 'File:Parc.jpg',
        title: 'Parc.jpg',
        thumbUrl:
          '/api/web-images/thumb?url=' +
          encodeURIComponent('https://thumb.wikimedia.org/parc.jpg') +
          '&exp=1893456000&sig=abc123',
        license: 'CC0',
      },
    ]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Parc.jpg');
    const img = fixture.nativeElement.querySelector('img') as HTMLImageElement | null;
    expect(img?.getAttribute('src')).toBe(
      '/api/web-images/thumb?url=' +
        encodeURIComponent('https://thumb.wikimedia.org/parc.jpg') +
        '&exp=1893456000&sig=abc123',
    );
    http.verify();
  });
});
