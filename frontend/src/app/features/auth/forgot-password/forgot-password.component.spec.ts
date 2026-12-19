import { describe, it, expect, beforeEach, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { ForgotPasswordComponent } from './forgot-password.component';
import { AuthService } from '../../../core/auth.service';

describe('ForgotPasswordComponent', () => {
  const authStub = { forgotPassword: vi.fn() };

  beforeEach(async () => {
    authStub.forgotPassword.mockReset();
    await TestBed.configureTestingModule({
      imports: [ForgotPasswordComponent],
      providers: [provideRouter([]), { provide: AuthService, useValue: authStub }],
    }).compileComponents();
  });

  it('envoie la demande et affiche le message neutre', () => {
    authStub.forgotPassword.mockReturnValue(of(undefined));
    const fixture = TestBed.createComponent(ForgotPasswordComponent);
    const comp = fixture.componentInstance as any;
    comp.form.setValue({ email: 'membre@example.com' });
    fixture.detectChanges();
    fixture.nativeElement.querySelector('form').dispatchEvent(new Event('submit'));
    expect(authStub.forgotPassword).toHaveBeenCalledWith('membre@example.com');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Si un compte est associé');
  });
});
