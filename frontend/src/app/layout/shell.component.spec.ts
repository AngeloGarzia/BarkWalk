import { describe, it, expect, beforeEach, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { signal } from '@angular/core';
import { ShellComponent } from './shell.component';
import { AuthService } from '../core/auth.service';
import { AdminApprovalReminderService } from '../core/admin-approval-reminder.service';
import { AttendanceReminderService } from '../core/attendance-reminder.service';

const authStub = {
  isLoggedIn: vi.fn().mockReturnValue(false),
  isAdmin: vi.fn().mockReturnValue(false),
  isCommunityOrg: vi.fn().mockReturnValue(false),
  canAccessCalendar: vi.fn().mockReturnValue(false),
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

const attendanceStub = {
  pending: signal<unknown[]>([]),
  pendingCount: signal(0),
  loading: signal(false),
  refresh: vi.fn(),
  ngOnDestroy: vi.fn(),
};

const approvalsStub = {
  pending: signal({ dogs: 0, profiles: 0, total: 0 }),
  pendingCount: signal(0),
  refresh: vi.fn(),
  ngOnDestroy: vi.fn(),
};

describe('ShellComponent', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ShellComponent],
      providers: [
        provideRouter([{ path: 'login', children: [] }]),
        { provide: AuthService, useValue: authStub },
        { provide: AttendanceReminderService, useValue: attendanceStub },
        { provide: AdminApprovalReminderService, useValue: approvalsStub },
      ],
    }).compileComponents();
  });

  // Vérifie la création de la coquille applicative.
  it('Se crée sans erreur.', () => {
    const fixture = TestBed.createComponent(ShellComponent);
    expect(fixture.componentInstance).toBeTruthy();
  });

  // La navigation inférieure est rendue.
  it('Rend la barre de navigation inférieure.', () => {
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const nav = fixture.nativeElement.querySelector('nav');
    expect(nav).not.toBeNull();
  });

  // Logo global : lien vers l’accueil.
  it('Affiche le logo Bark & Walk vers l’accueil.', async () => {
    const fixture = TestBed.createComponent(ShellComponent);
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/login');
    fixture.detectChanges();
    const brand = fixture.nativeElement.querySelector('a.brand');
    expect(brand).not.toBeNull();
    expect(brand.getAttribute('href')).toBe('/');
    expect(brand.textContent).toContain('BARK');
    expect(brand.textContent).toContain('WALK');
  });

  // Pas de retour sur l’accueil (route initiale).
  it('Masque le bouton Retour sur l’accueil.', () => {
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('button.back-btn')).toBeNull();
  });

  // Pied de page : liens vers les trois pages légales publiques.
  it('Ouvre le menu Balades avec Catalogue et Agenda.', () => {
    authStub.canAccessCalendar.mockReturnValue(true);
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const walks = [...fixture.nativeElement.querySelectorAll('button.tab')].find((btn: HTMLButtonElement) =>
      (btn.getAttribute('aria-label') || '').startsWith('Balades'),
    );
    walks.click();
    fixture.detectChanges();
    const menu = fixture.nativeElement.querySelector('.walks-menu');
    expect(menu).not.toBeNull();
    expect(menu.textContent).toContain('Catalogue');
    expect(menu.textContent).toContain('Agenda');
    authStub.canAccessCalendar.mockReturnValue(false);
  });

  it('Affiche un warning clignotant sur Profil uniquement pour un admin.', () => {
    authStub.loggedIn.set(true);
    authStub.isAdmin.mockReturnValue(true);
    approvalsStub.pendingCount.set(2);
    const adminFixture = TestBed.createComponent(ShellComponent);
    adminFixture.detectChanges();
    const profile = adminFixture.nativeElement.querySelector(
      'a.tab[aria-label="Profil — approbations à valider"]',
    );
    expect(profile).not.toBeNull();
    expect(profile.querySelector('.warn-logo')).not.toBeNull();
    adminFixture.destroy();

    authStub.isAdmin.mockReturnValue(false);
    const memberFixture = TestBed.createComponent(ShellComponent);
    memberFixture.detectChanges();
    expect(memberFixture.nativeElement.querySelector('.warn-logo')).toBeNull();
    memberFixture.destroy();

    authStub.loggedIn.set(false);
    authStub.isAdmin.mockReturnValue(false);
    approvalsStub.pendingCount.set(0);
  });

  it('Affiche les liens légaux du pied de page.', () => {
    const fixture = TestBed.createComponent(ShellComponent);
    fixture.detectChanges();
    const footer = fixture.nativeElement.querySelector('footer.app-footer');
    expect(footer).not.toBeNull();
    const hrefs = [...footer.querySelectorAll('a')].map((a: HTMLAnchorElement) => a.getAttribute('href'));
    expect(hrefs).toContain('/legal/confidentialite');
    expect(hrefs).toContain('/legal/mentions-legales');
    expect(hrefs).toContain('/legal/cgu');
  });
});
