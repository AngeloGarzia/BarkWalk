import { describe, it, expect, beforeEach, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ActivatedRoute } from '@angular/router';
import { of } from 'rxjs';
import { ResetPasswordComponent } from './reset-password.component';
import { AuthService } from '../../../core/auth.service';

describe('ResetPasswordComponent', () => {
  const authStub = { resetPassword: vi.fn() };

  beforeEach(async () => {
    authStub.resetPassword.mockReset();
    await TestBed.configureTestingModule({
      imports: [ResetPasswordComponent],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: authStub },
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: { get: () => 'reset-tok' } } } },
      ],
    }).compileComponents();
  });

  it('refuse un mot de passe trop court', () => {
    const fixture = TestBed.createComponent(ResetPasswordComponent);
    const comp = fixture.componentInstance as any;
    fixture.detectChanges();
    comp.form.setValue({ password: 'short' });
    expect(comp.form.invalid).toBe(true);
  });

  it('envoie le jeton et le nouveau mot de passe', () => {
    authStub.resetPassword.mockReturnValue(of(undefined));
    const fixture = TestBed.createComponent(ResetPasswordComponent);
    const comp = fixture.componentInstance as any;
    fixture.detectChanges();
    comp.form.setValue({ password: 'Secret12chars!' });
    fixture.nativeElement.querySelector('form').dispatchEvent(new Event('submit'));
    expect(authStub.resetPassword).toHaveBeenCalledWith('reset-tok', 'Secret12chars!');
  });
});
