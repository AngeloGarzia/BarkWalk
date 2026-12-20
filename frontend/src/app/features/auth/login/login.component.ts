// Formulaire de connexion.
import { Component, inject, signal, ChangeDetectionStrategy } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth.service';

type DemoAccount = { email: string; role: string };
type DemoGroup = { title: string; open: boolean; accounts: DemoAccount[] };

function numbered(prefix: string, count: number, role: string): DemoAccount[] {
  return Array.from({ length: count }, (_, i) => {
    const n = String(i + 1).padStart(2, '0');
    return { email: `${prefix}${n}@barkwalk.fr`, role };
  });
}

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink],
  template: `
    <div class="auth-page">
      <div class="auth-card">
        <h1>{{ forgotMode() ? 'Mot de passe oublié' : 'Connexion' }}</h1>
        @if (error()) {
          <p class="banner error" role="alert">{{ error() }}</p>
        }
        @if (info()) {
          <p class="banner info" role="status">{{ info() }}</p>
        }

        @if (!forgotMode()) {
          <form [formGroup]="form" (ngSubmit)="submit()">
            <label>
              E-mail
              <input formControlName="email" type="email" autocomplete="email" />
            </label>
            <label>
              Mot de passe
              <div class="password-field">
                <input
                  formControlName="password"
                  [type]="showPassword() ? 'text' : 'password'"
                  autocomplete="current-password"
                />
                <button
                  type="button"
                  class="toggle-visibility"
                  (click)="showPassword.set(!showPassword())"
                  [attr.aria-label]="showPassword() ? 'Masquer le mot de passe' : 'Afficher le mot de passe'"
                  [attr.aria-pressed]="showPassword()"
                >
                  @if (showPassword()) {
                    <svg viewBox="0 0 24 24" width="20" height="20" aria-hidden="true">
                      <path
                        d="M3 3l18 18M10.6 10.6a2 2 0 0 0 2.8 2.8M9.9 5.1A9.8 9.8 0 0 1 12 5c5 0 9.3 3.1 11 7.5a11.6 11.6 0 0 1-3.2 4.2M6.1 6.1A11.7 11.7 0 0 0 1 12.5C2.7 16.9 7 20 12 20c1.4 0 2.7-.3 3.9-.7"
                        fill="none"
                        stroke="currentColor"
                        stroke-width="1.8"
                        stroke-linecap="round"
                        stroke-linejoin="round"
                      />
                    </svg>
                  } @else {
                    <svg viewBox="0 0 24 24" width="20" height="20" aria-hidden="true">
                      <path
                        d="M1 12.5C2.7 8.1 7 5 12 5s9.3 3.1 11 7.5C21.3 16.9 17 20 12 20S2.7 16.9 1 12.5Z"
                        fill="none"
                        stroke="currentColor"
                        stroke-width="1.8"
                      />
                      <circle cx="12" cy="12.5" r="3" fill="none" stroke="currentColor" stroke-width="1.8" />
                    </svg>
                  }
                </button>
              </div>
            </label>
            <div class="forgot-row">
              <button type="button" class="linkish" (click)="openForgot()">Mot de passe oublié&nbsp;?</button>
            </div>
            <button type="submit" class="primary" [disabled]="loading() || form.invalid">
              {{ loading() ? 'Connexion…' : 'Se connecter' }}
            </button>
          </form>
          <p class="auth-link">
            Pas encore inscrit&nbsp;? <a routerLink="/register">Créer un compte</a>
          </p>
          <div class="demo-hint">
            <p>Comptes démo (mot de passe <code>Admin123!</code>) — cliquez pour remplir :</p>
            <div class="demo-groups">
              @for (group of demoGroups; track group.title) {
                <details class="demo-group" [open]="group.open">
                  <summary>{{ group.title }} ({{ group.accounts.length }})</summary>
                  <ul>
                    @for (acc of group.accounts; track acc.email) {
                      <li>
                        <button type="button" class="demo-fill" (click)="fillDemo(acc.email)">
                          {{ acc.email }} — {{ acc.role }}
                        </button>
                      </li>
                    }
                  </ul>
                </details>
              }
            </div>
          </div>
        } @else {
          <p class="forgot-copy">
            Indiquez votre e-mail : si un compte existe, vous recevrez un lien pour choisir un nouveau mot de passe.
          </p>
          <form [formGroup]="forgotForm" (ngSubmit)="submitForgot()">
            <label>
              E-mail
              <input formControlName="email" type="email" autocomplete="email" />
            </label>
            <button type="submit" class="primary" [disabled]="loading() || forgotForm.invalid">
              {{ loading() ? 'Envoi…' : 'Envoyer le lien' }}
            </button>
          </form>
          <p class="auth-link">
            <button type="button" class="linkish" (click)="closeForgot()">Retour à la connexion</button>
          </p>
        }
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
        max-width: 480px;
        box-shadow: var(--shadow-md);
      }
      h1 {
        font-family: var(--font-display);
        margin-top: 0;
        margin-bottom: 1.35rem;
        color: var(--forest-deep);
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
      input {
        padding: 0.65rem 0.85rem;
        border: 1px solid var(--line);
        border-radius: var(--radius-sm);
        font-size: 1rem;
        font-family: var(--font-body);
        outline: none;
        background: var(--bg);
        transition: border-color 0.15s;
        width: 100%;
        box-sizing: border-box;
      }
      input:focus {
        border-color: var(--forest);
      }
      .password-field {
        position: relative;
        display: flex;
        align-items: center;
      }
      .password-field input {
        padding-right: 2.75rem;
      }
      .toggle-visibility {
        position: absolute;
        right: 0.35rem;
        top: 50%;
        transform: translateY(-50%);
        width: 2.25rem;
        height: 2.25rem;
        margin: 0;
        padding: 0;
        border: none;
        border-radius: var(--radius-sm);
        background: transparent;
        color: var(--muted);
        cursor: pointer;
        display: grid;
        place-items: center;
        box-shadow: none;
      }
      .toggle-visibility:hover {
        color: var(--forest);
        background: color-mix(in srgb, var(--forest) 8%, transparent);
      }
      .forgot-row {
        display: flex;
        justify-content: flex-end;
        margin: -0.35rem 0 0.85rem;
      }
      .linkish {
        border: none;
        background: transparent;
        color: var(--forest);
        font: inherit;
        font-size: 0.88rem;
        font-weight: 700;
        cursor: pointer;
        padding: 0;
        margin: 0;
        width: auto;
        box-shadow: none;
        text-decoration: underline;
        text-underline-offset: 2px;
      }
      .linkish:hover {
        color: var(--forest-deep);
      }
      .forgot-copy {
        margin: 0 0 1rem;
        color: var(--muted);
        font-size: 0.92rem;
        line-height: 1.45;
      }
      .banner {
        margin: 0 0 1rem;
        padding: 0.7rem 0.85rem;
        border-radius: var(--radius-sm);
        font-size: 0.9rem;
      }
      .banner.error {
        background: color-mix(in srgb, #c0392b 12%, #fff);
        color: #8b1e14;
        border: 1px solid color-mix(in srgb, #c0392b 30%, var(--line));
      }
      .banner.info {
        background: color-mix(in srgb, var(--forest) 10%, #fff);
        color: var(--forest-deep);
        border: 1px solid color-mix(in srgb, var(--forest) 28%, var(--line));
      }
      button.primary {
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
        margin-top: 0.25rem;
        box-shadow: 0 6px 16px rgba(232, 135, 42, 0.28);
        transition: background 0.15s;
      }
      button.primary:hover {
        background: var(--cta-hover);
      }
      button.primary:disabled {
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
      .demo-hint {
        margin-top: 1.25rem;
        padding-top: 1rem;
        border-top: 1px solid var(--line);
        font-size: 0.82rem;
        color: var(--muted);
      }
      .demo-hint p {
        margin: 0 0 0.45rem;
      }
      .demo-hint code {
        font-family: ui-monospace, Consolas, monospace;
        color: var(--forest-deep);
        background: var(--forest-soft);
        padding: 0.1rem 0.35rem;
        border-radius: 6px;
      }
      .demo-groups {
        display: flex;
        flex-direction: column;
        gap: 0.45rem;
        max-height: 280px;
        overflow: auto;
        padding-right: 0.25rem;
      }
      .demo-group {
        border: 1px solid var(--line);
        border-radius: var(--radius-sm);
        background: color-mix(in srgb, var(--forest-soft) 35%, transparent);
      }
      .demo-group summary {
        cursor: pointer;
        font-weight: 700;
        color: var(--forest-deep);
        padding: 0.45rem 0.65rem;
        list-style: none;
      }
      .demo-group summary::-webkit-details-marker {
        display: none;
      }
      .demo-group summary::before {
        content: '▸ ';
        color: var(--forest);
      }
      .demo-group[open] summary::before {
        content: '▾ ';
      }
      .demo-hint ul {
        list-style: none;
        margin: 0;
        padding: 0.15rem 0.65rem 0.55rem;
        display: flex;
        flex-direction: column;
        gap: 0.15rem;
      }
      .demo-fill {
        border: none;
        background: transparent;
        color: var(--forest);
        font-weight: 600;
        font-size: 0.78rem;
        cursor: pointer;
        padding: 0.15rem 0;
        text-align: left;
        width: 100%;
        margin: 0;
        box-shadow: none;
        word-break: break-all;
      }
      .demo-fill:hover {
        text-decoration: underline;
      }
    `,
  ],
})
export class LoginComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder);

  protected readonly error = signal<string | null>(null);
  protected readonly info = signal<string | null>(null);
  protected readonly loading = signal(false);
  protected readonly showPassword = signal(false);
  protected readonly forgotMode = signal(false);

  protected readonly demoGroups: DemoGroup[] = [
    {
      title: 'Rôles principaux',
      open: true,
      accounts: [
        { email: 'admin@barkwalk.fr', role: 'ADMIN' },
        { email: 'user@barkwalk.fr', role: 'USER' },
        { email: 'member@barkwalk.fr', role: 'MEMBER' },
        { email: 'org@barkwalk.fr', role: 'COMMUNITY_ORG' },
        { email: 'walker@barkwalk.fr', role: 'WALKER_STAFF' },
        { email: 'indep@barkwalk.fr', role: 'WALKER_INDEP' },
        { email: 'alice@example.com', role: 'COMMUNITY_ORG' },
        { email: 'paul@barkwalk.fr', role: 'MEMBER' },
        { email: 'sofia@barkwalk.fr', role: 'MEMBER' },
        { email: 'marc@barkwalk.fr', role: 'MEMBER' },
      ],
    },
    {
      title: 'Encadrants',
      open: false,
      accounts: numbered('encadrant', 10, 'COMMUNITY_ORG'),
    },
    {
      title: 'Salariés',
      open: false,
      accounts: numbered('salarie', 3, 'WALKER_STAFF'),
    },
    {
      title: 'Indépendants',
      open: false,
      accounts: numbered('indep', 15, 'WALKER_INDEP'),
    },
    {
      title: 'Utilisateurs',
      open: false,
      accounts: numbered('user', 30, 'USER / MEMBER'),
    },
  ];

  protected readonly form = this.fb.nonNullable.group({
    email: ['', [Validators.required, Validators.email]],
    password: ['', Validators.required],
  });

  protected readonly forgotForm = this.fb.nonNullable.group({
    email: ['', [Validators.required, Validators.email]],
  });

  protected fillDemo(email: string): void {
    this.form.setValue({ email, password: 'Admin123!' });
    this.error.set(null);
    this.info.set(null);
  }

  protected openForgot(): void {
    this.forgotMode.set(true);
    this.error.set(null);
    this.info.set(null);
    this.forgotForm.setValue({ email: this.form.controls.email.value || '' });
  }

  protected closeForgot(): void {
    this.forgotMode.set(false);
    this.error.set(null);
    this.info.set(null);
  }

  protected submit(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.error.set(null);
    this.info.set(null);
    this.auth.login(this.form.getRawValue()).subscribe({
      next: () => this.router.navigate(['/']),
      error: () => {
        this.error.set('Identifiants incorrects. Vérifiez votre e-mail et mot de passe.');
        this.loading.set(false);
      },
    });
  }

  protected submitForgot(): void {
    if (this.forgotForm.invalid) {
      this.forgotForm.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.error.set(null);
    this.info.set(null);
    const email = this.forgotForm.controls.email.value.trim();
    this.auth.forgotPassword(email).subscribe({
      next: () => {
        this.loading.set(false);
        this.info.set(
          'Si un compte est associé à cet e-mail, un lien vient d’être envoyé. Vérifiez votre boîte (et les indésirables).',
        );
      },
      error: () => {
        this.loading.set(false);
        // Même message pour éviter l’énumération d’e-mails
        this.info.set(
          'Si un compte est associé à cet e-mail, un lien vient d’être envoyé. Vérifiez votre boîte (et les indésirables).',
        );
      },
    });
  }
}
