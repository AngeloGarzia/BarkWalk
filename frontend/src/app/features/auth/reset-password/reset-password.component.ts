import { Component, inject, signal, OnInit } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth.service';

@Component({
  selector: 'app-reset-password',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink],
  template: `
    <div class="auth-page">
      <div class="auth-card">
        <h1>Nouveau mot de passe</h1>
        @if (error()) {
          <p class="banner error" role="alert">{{ error() }}</p>
        }
        @if (info()) {
          <p class="banner info" role="status">{{ info() }}</p>
        }
        <form [formGroup]="form" (ngSubmit)="submit()">
          <label>
            Mot de passe
            <input
              formControlName="password"
              type="password"
              autocomplete="new-password"
              placeholder="12 caractères minimum"
            />
          </label>
          <button type="submit" [disabled]="loading() || form.invalid || !token">
            {{ loading() ? 'Enregistrement…' : 'Enregistrer' }}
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
      .banner {
        padding: 0.75rem 1rem;
        border-radius: var(--radius-sm);
      }
      .banner.error {
        background: #fde8e8;
      }
      .banner.info {
        background: #e8f5ee;
      }
      .auth-link a {
        color: var(--forest);
        font-weight: 700;
      }
    `,
  ],
})
export class ResetPasswordComponent implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly fb = inject(FormBuilder);

  protected token: string | null = null;
  protected readonly error = signal<string | null>(null);
  protected readonly info = signal<string | null>(null);
  protected readonly loading = signal(false);
  protected readonly form = this.fb.nonNullable.group({
    password: ['', [Validators.required, Validators.minLength(12)]],
  });

  ngOnInit(): void {
    this.token = this.route.snapshot.queryParamMap.get('token');
    if (!this.token) {
      this.error.set('Lien de réinitialisation incomplet.');
    }
  }

  protected submit(): void {
    if (this.form.invalid || !this.token) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.error.set(null);
    this.auth.resetPassword(this.token, this.form.controls.password.value).subscribe({
      next: () => {
        this.loading.set(false);
        this.info.set('Mot de passe mis à jour. Vous pouvez vous reconnecter.');
      },
      error: () => {
        this.loading.set(false);
        this.error.set('Ce lien est invalide, expiré ou déjà utilisé.');
      },
    });
  }
}
