import { describe, it, expect, beforeEach, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ActivatedRoute } from '@angular/router';
import { of, throwError } from 'rxjs';
import { VerifyEmailComponent } from './verify-email.component';
import { AuthService } from '../../../core/auth.service';

describe('VerifyEmailComponent', () => {
  const authStub = { verifyEmail: vi.fn() };

  beforeEach(async () => {
    authStub.verifyEmail.mockReset();
    await TestBed.configureTestingModule({
      imports: [VerifyEmailComponent],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: authStub },
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: { get: () => 'tok' } } } },
      ],
    }).compileComponents();
  });

  it('affiche le succès après vérification', () => {
    authStub.verifyEmail.mockReturnValue(of(undefined));
    const fixture = TestBed.createComponent(VerifyEmailComponent);
    fixture.detectChanges();
    expect(authStub.verifyEmail).toHaveBeenCalledWith('tok');
    expect(fixture.nativeElement.textContent).toContain('Votre e-mail est vérifié');
  });

  it('affiche une erreur si le jeton est refusé', () => {
    authStub.verifyEmail.mockReturnValue(throwError(() => new Error('bad')));
    const fixture = TestBed.createComponent(VerifyEmailComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('invalide');
  });
});
