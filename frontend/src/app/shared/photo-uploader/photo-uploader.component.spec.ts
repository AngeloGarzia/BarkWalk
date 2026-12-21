import { describe, it, expect, beforeEach, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withXhr } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { PhotoUploaderComponent } from './photo-uploader.component';
import { AuthService } from '../../core/auth.service';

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
  ensureFreshAccessToken: vi.fn(),
  accessTokenTtlMs: vi.fn().mockReturnValue(null),
  isAccessExpiringSoon: vi.fn().mockReturnValue(true),
};

describe('PhotoUploaderComponent', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PhotoUploaderComponent],
      providers: [
        provideHttpClient(withXhr()),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: authStub },
      ],
    }).compileComponents();
  });

  // Vérifie la création du composant d'upload photo.
  it('Se crée sans erreur.', () => {
    const fixture = TestBed.createComponent(PhotoUploaderComponent);
    fixture.componentInstance.uploadUrl = '/api/test/photos';
    expect(fixture.componentInstance).toBeTruthy();
  });

  // La liste de photos est vide par défaut.
  it('Aucune photo chargée par défaut.', () => {
    const fixture = TestBed.createComponent(PhotoUploaderComponent);
    fixture.componentInstance.uploadUrl = '/api/test/photos';
    fixture.detectChanges();
    const comp = fixture.componentInstance as any;
    expect(comp.photos()).toEqual([]);
  });

  // Le bouton Web n'apparaît que pour les photos d'accroche.
  it('Affiche le bouton Web seulement si webImportUrl est fourni.', () => {
    const withoutWeb = TestBed.createComponent(PhotoUploaderComponent);
    withoutWeb.componentInstance.uploadUrl = '/api/test/photos';
    withoutWeb.detectChanges();
    expect(withoutWeb.nativeElement.querySelector('button.web')).toBeNull();

    const withWeb = TestBed.createComponent(PhotoUploaderComponent);
    withWeb.componentInstance.uploadUrl = '/api/test/photos';
    withWeb.componentInstance.webImportUrl = '/api/walks/1/photos/from-web';
    withWeb.detectChanges();
    expect(withWeb.nativeElement.querySelector('button.web')?.textContent?.trim()).toBe('Web');
  });

  // initialPhotos peuple la liste.
  it('Désactive l’envoi tant que le consentement photo n’est pas confirmé.', () => {
    const fixture = TestBed.createComponent(PhotoUploaderComponent);
    fixture.componentInstance.uploadUrl = '/api/walks/1/photos?kind=GALLERY';
    fixture.componentInstance.requireConsent = true;
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('personnes reconnaissables');
    const fileInput = fixture.nativeElement.querySelector('input[type="file"]') as HTMLInputElement;
    expect(fileInput.disabled).toBe(true);
    const checkbox = fixture.nativeElement.querySelector('label.consent input') as HTMLInputElement;
    checkbox.click();
    fixture.detectChanges();
    expect(fileInput.disabled).toBe(false);
  });

  it('Affiche le bouton de signalement pour une photo de balade.', () => {
    const fixture = TestBed.createComponent(PhotoUploaderComponent);
    fixture.componentInstance.uploadUrl = '/api/walks/1/photos?kind=GALLERY';
    fixture.componentInstance.reportable = true;
    fixture.componentInstance.initialPhotos = [{ id: 9, url: 'https://example.com/w.jpg', sortOrder: 0 }];
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Signaler cette photo');
  });

  it('Refuse le WebP et n’accepte que JPEG et PNG.', () => {
    const fixture = TestBed.createComponent(PhotoUploaderComponent);
    fixture.componentInstance.uploadUrl = '/api/test/photos';
    fixture.detectChanges();
    const fileInput = fixture.nativeElement.querySelector('input[type="file"]') as HTMLInputElement;
    expect(fileInput.accept).toBe('image/jpeg,image/png');
    expect(fixture.nativeElement.textContent).not.toContain('JPEG / PNG · max 5 Mo');

    const file = new File([new Uint8Array([1, 2, 3])], 'photo.webp', { type: 'image/webp' });
    Object.defineProperty(fileInput, 'files', { value: [file] });
    fileInput.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Formats acceptés : JPEG, PNG');
  });

  it('Affiche l’attribution CC BY-SA sous la photo importée.', () => {
    const fixture = TestBed.createComponent(PhotoUploaderComponent);
    fixture.componentInstance.uploadUrl = '/api/walks/1/photos?kind=PROMO';
    fixture.componentInstance.initialPhotos = [
      {
        id: 3,
        url: 'https://example.com/parc.jpg',
        sortOrder: 0,
        author: 'Alice',
        licenseShortName: 'CC BY-SA 4.0',
        licenseUrl: 'https://creativecommons.org/licenses/by-sa/4.0/',
        sourceUrl: 'https://commons.wikimedia.org/wiki/File:Parc.jpg',
      },
    ];
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('Photo :');
    expect(text).toContain('Alice');
    expect(text).toContain('CC BY-SA 4.0');
    expect(text).toContain('Wikimedia Commons');
  });

  it('Charge les photos initiales via le setter initialPhotos.', () => {
    const fixture = TestBed.createComponent(PhotoUploaderComponent);
    fixture.componentInstance.uploadUrl = '/api/test/photos';
    fixture.componentInstance.initialPhotos = [
      { id: 1, url: 'https://example.com/img.jpg', sortOrder: 0 },
    ];
    fixture.detectChanges();
    const comp = fixture.componentInstance as any;
    expect(comp.photos().length).toBe(1);
  });
});
