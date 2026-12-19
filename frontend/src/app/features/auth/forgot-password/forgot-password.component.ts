import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth.service';

@Component({
  selector: 'app-forgot-password',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink],
  template: `
    <div class="auth-page">
      <div class="auth-card">
        <h1>Mot de passe oublié</h1>
        @if (info()) {
          <p class="banner info" role="status">{{ info() }}</p>
        }
        <form [formGroup]="form" (ngSubmit)="submit()">
          <label>
            E-mail
            <input formControlName="email" type="email" autocomplete="email" />
          </label>
          <button type="submit" [disabled]="loading() || form.invalid">
            {{ loading() ? 'Envoi…' : 'Envoyer le lien' }}
          </button>
        </form>
        <p class="auth-link"><a routerLink="/login">Retour à la connexion</a></p>
      </div>
    </div>
  `,
  styles: [
    `
      .auth-page {
        display: flex;
        align-items: center;
        justify-content: center;
        min-height: 70vh;
        padding: 1rem;
      }
      .auth-card {
        background: var(--surface);
        border: 1px solid var(--line);
        border-radius: var(--radius-lg);
        padding: 1.75rem 1.5rem;
        width: 100%;
        max-width: 420px;
      }
      h1 {
        font-family: var(--font-display);
        margin-top: 0;
        color: var(--forest-deep);
      }
      label {
        display: flex;
        flex-direction: column;
        gap: 4px;
        margin-bottom: 1rem;
        font-weight: 600;
      }
      input,
      button {
        padding: 0.65rem 0.85rem;
        border-radius: var(--radius-sm);
        font-size: 1rem;
      }
      button {
        width: 100%;
        border: 0;
        background: var(--forest);
        color: #fff;
        font-weight: 700;
      }
      .banner.info {
        background: #e8f5ee;
        padding: 0.75rem 1rem;
        border-radius: var(--radius-sm);
      }
      .auth-link a {
        color: var(--forest);
        font-weight: 700;
      }
    `,
  ],
})
export class ForgotPasswordComponent {
  private readonly auth = inject(AuthService);
  private readonly fb = inject(FormBuilder);

  protected readonly info = signal<string | null>(null);
  protected readonly loading = signal(false);
  protected readonly form = this.fb.nonNullable.group({
    email: ['', [Validators.required, Validators.email]],
  });

  protected submit(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    const email = this.form.controls.email.value.trim();
    this.auth.forgotPassword(email).subscribe({
      next: () => this.done(),
      error: () => this.done(),
    });
  }

  private done(): void {
    this.loading.set(false);
    this.info.set(
      'Si un compte est associé à cet e-mail, un lien vient d’être envoyé. Vérifiez votre boîte (et les indésirables).',
    );
  }
}
