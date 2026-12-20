import { describe, it, expect, beforeEach, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withXhr } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { of } from 'rxjs';
import { RegisterComponent } from './register.component';
import { AuthService } from '../../../core/auth.service';

const authStub = {
  isLoggedIn: vi.fn().mockReturnValue(false),
  isAdmin: vi.fn().mockReturnValue(false),
  hasRole: vi.fn().mockReturnValue(false),
  getToken: vi.fn().mockReturnValue(null),
  getRefreshToken: vi.fn().mockReturnValue(null),
  loggedIn: signal(false),
  roles: signal<string[]>([]),
  userId: signal<number | null>(null),
  login: vi.fn(),
  logout: vi.fn(),
  register: vi.fn(),
  refreshSession: vi.fn(),
  ensureFreshAccessToken: vi.fn(),
  accessTokenTtlMs: vi.fn().mockReturnValue(null),
  isAccessExpiringSoon: vi.fn().mockReturnValue(true),
};

describe('RegisterComponent', () => {
  beforeEach(async () => {
    authStub.register.mockReset();
    await TestBed.configureTestingModule({
      imports: [RegisterComponent],
      providers: [
        provideHttpClient(withXhr()),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: AuthService, useValue: authStub },
      ],
    }).compileComponents();
  });

  // Vérifie la création du formulaire d'inscription.
  it('Se crée sans erreur.', () => {
    const fixture = TestBed.createComponent(RegisterComponent);
    expect(fixture.componentInstance).toBeTruthy();
  });

  // Le formulaire est invalide sans données.
  it("Formulaire invalide à l'initialisation.", () => {
    const fixture = TestBed.createComponent(RegisterComponent);
    const comp = fixture.componentInstance as any;
    expect(comp.form.invalid).toBe(true);
  });

  // Le formulaire est valide avec toutes les données requises.
  it('Formulaire valide avec toutes les données requises.', () => {
    const fixture = TestBed.createComponent(RegisterComponent);
    const comp = fixture.componentInstance as any;
    comp.form.setValue({
      firstName: 'Camille',
      lastName: 'Martin',
      email: 'membre@example.com',
      password: 'Password12!!',
      acceptTerms: true,
    });
    expect(comp.form.valid).toBe(true);
  });

  it('Désactive le bouton tant que les CGU ne sont pas acceptées.', () => {
    const fixture = TestBed.createComponent(RegisterComponent);
    const comp = fixture.componentInstance as any;
    comp.form.setValue({
      firstName: 'Camille',
      lastName: 'Martin',
      email: 'membre@example.com',
      password: 'Password12!!',
      acceptTerms: false,
    });
    fixture.detectChanges();
    const button = fixture.nativeElement.querySelector('button[type="submit"]') as HTMLButtonElement;
    expect(button.disabled).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('J’ai plus de 18 ans');
    const hrefs = [...fixture.nativeElement.querySelectorAll('a')].map((a: HTMLAnchorElement) =>
      a.getAttribute('href'),
    );
    expect(hrefs).toContain('/legal/cgu');
    expect(hrefs).toContain('/legal/confidentialite');
    comp.form.controls.acceptTerms.setValue(true);
    fixture.detectChanges();
    expect(button.disabled).toBe(false);
  });

  it('Envoie acceptTerms à l’inscription.', () => {
    authStub.register.mockReturnValue(of({ message: 'Vérifiez votre boîte mail' }));
    const fixture = TestBed.createComponent(RegisterComponent);
    const comp = fixture.componentInstance as any;
    comp.form.setValue({
      firstName: 'Camille',
      lastName: 'Martin',
      email: 'membre@example.com',
      password: 'Password12!!',
      acceptTerms: true,
    });
    fixture.detectChanges();
    fixture.nativeElement.querySelector('form').dispatchEvent(new Event('submit'));
    expect(authStub.register).toHaveBeenCalledWith(
      expect.objectContaining({ acceptTerms: true, email: 'membre@example.com' }),
    );
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Vérifiez votre boîte mail');
  });
});
