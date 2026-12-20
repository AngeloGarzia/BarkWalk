// Inscription d'un nouveau compte.
import { Component, inject, signal, ChangeDetectionStrategy } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth.service';

@Component({
  selector: 'app-register',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink],
  template: `
    <div class="auth-page">
      <div class="auth-card">
        <h1>Créer un compte</h1>
        @if (error()) {
          <p class="banner error" role="alert">{{ error() }}</p>
        }
        @if (success()) {
          <p class="banner success" role="status">{{ success() }}</p>
        }
        <form [formGroup]="form" (ngSubmit)="submit()">
          <div class="row">
            <label>
              Prénom
              <input formControlName="firstName" type="text" autocomplete="given-name" />
            </label>
            <label>
              Nom
              <input formControlName="lastName" type="text" autocomplete="family-name" />
            </label>
          </div>
          <label>
            E-mail
            <input formControlName="email" type="email" autocomplete="email" />
          </label>
          <label>
            Mot de passe
            <input
              formControlName="password"
              type="password"
              autocomplete="new-password"
              placeholder="12 caractères minimum"
            />
          </label>
          <label class="check">
            <input formControlName="acceptTerms" type="checkbox" />
            <span>
              J’ai plus de 18 ans et j’accepte les
              <a routerLink="/legal/cgu" (click)="$event.stopPropagation()">CGU</a>
              et la
              <a routerLink="/legal/confidentialite" (click)="$event.stopPropagation()">politique de confidentialité</a>
            </span>
          </label>
          <button type="submit" [disabled]="loading() || form.invalid">
            {{ loading() ? 'Inscription…' : "S'inscrire" }}
          </button>
        </form>
        <p class="auth-link">
          Déjà inscrit&nbsp;? <a routerLink="/login">Se connecter</a>
        </p>
        <p class="legal-links">
          <a routerLink="/legal/confidentialite">Politique de confidentialité</a>
          <a routerLink="/legal/mentions-legales">Mentions légales</a>
          <a routerLink="/legal/cgu">CGU</a>
        </p>
      </div>
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.Eager,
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
        max-width: 460px;
        box-shadow: var(--shadow-md);
      }
      h1 {
        font-family: var(--font-display);
        margin-top: 0;
        margin-bottom: 1.35rem;
        color: var(--forest-deep);
      }
      .row {
        display: grid;
        grid-template-columns: 1fr 1fr;
        gap: 0.75rem;
      }
      label {
        display: flex;
        flex-direction: column;
        gap: 4px;
        margin-bottom: 1rem;
        font-size: 0.9rem;
        font-weight: 600;
        color: var(--ink);
      }
      label.check {
        flex-direction: row;
        align-items: flex-start;
        gap: 0.5rem;
        font-weight: 500;
      }
      label.check a {
        color: var(--forest);
        font-weight: 700;
        text-decoration: underline;
      }
      input {
        padding: 0.65rem 0.85rem;
        border: 1px solid var(--line);
        border-radius: var(--radius-sm);
        font-size: 1rem;
        font-family: var(--font-body);
        outline: none;
        background: var(--bg);
        transition: border-color 0.15s;
      }
      input:focus {
        border-color: var(--forest);
      }
      button {
        width: 100%;
        padding: 0.85rem;
        background: var(--cta);
        color: var(--on-cta);
        border: none;
        border-radius: var(--radius-pill);
        font-size: 1rem;
        font-weight: 700;
        font-family: var(--font-display);
        cursor: pointer;
        margin-top: 0.5rem;
        box-shadow: 0 6px 16px rgba(232, 135, 42, 0.28);
        transition: background 0.15s;
      }
      button:hover {
        background: var(--cta-hover);
      }
      button:disabled {
        opacity: 0.6;
        cursor: not-allowed;
      }
      .auth-link {
        text-align: center;
        margin-top: 1.25rem;
        color: var(--muted);
        font-size: 0.9rem;
      }
      .auth-link a {
        color: var(--forest);
        font-weight: 700;
      }
      .legal-links {
        display: flex;
        flex-wrap: wrap;
        justify-content: center;
        gap: 0.35rem 0.85rem;
        margin: 0.75rem 0 0;
        font-size: 0.78rem;
      }
      .legal-links a {
        color: var(--muted);
        font-weight: 600;
        text-decoration: underline;
      }
    `,
  ],
})
export class RegisterComponent {
  private readonly auth = inject(AuthService);
  private readonly fb = inject(FormBuilder);

  protected readonly error = signal<string | null>(null);
  protected readonly success = signal<string | null>(null);
  protected readonly loading = signal(false);

  protected readonly form = this.fb.nonNullable.group({
    firstName: ['', Validators.required],
    lastName: ['', Validators.required],
    email: ['', [Validators.required, Validators.email]],
    password: ['', [Validators.required, Validators.minLength(12)]],
    acceptTerms: [false, Validators.requiredTrue],
  });

  protected submit(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.error.set(null);
    this.success.set(null);
    const raw = this.form.getRawValue();
    this.auth.register({
      email: raw.email,
      password: raw.password,
      firstName: raw.firstName,
      lastName: raw.lastName,
      cityId: null,
      acceptTerms: raw.acceptTerms,
    }).subscribe({
      next: () => {
        this.success.set('Vérifiez votre boîte mail');
        this.loading.set(false);
      },
      error: () => {
        this.error.set("Échec de l'inscription. Réessayez plus tard.");
        this.loading.set(false);
      },
    });
  }
}
