// Création de compte à partir d'une invitation admin.
import { Component, OnInit, inject, signal, ChangeDetectionStrategy } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth.service';

@Component({
  selector: 'app-invite',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink],
  template: `
    <div class="auth-page">
      <div class="auth-card">
        <h1>Créer votre compte</h1>
        @if (error()) {
          <p class="banner error" role="alert">{{ error() }}</p>
        }
        @if (loadingPreview()) {
          <p class="muted">Vérification de l'invitation…</p>
        } @else if (ready()) {
          <p class="hint">Choisissez un mot de passe. Vous serez ensuite connecté.</p>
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
              <input formControlName="email" type="email" autocomplete="email" readonly />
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
                <a routerLink="/legal/confidentialite" (click)="$event.stopPropagation()"
                  >politique de confidentialité</a
                >
              </span>
            </label>
            <button type="submit" [disabled]="loading() || form.invalid">
              {{ loading() ? 'Création…' : 'Créer mon compte et me connecter' }}
            </button>
          </form>
        }
        <p class="auth-link"><a routerLink="/login">Retour à la connexion</a></p>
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
        margin-bottom: 1rem;
        color: var(--forest-deep);
      }
      .hint,
      .muted {
        color: var(--muted);
        font-size: 0.9rem;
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
      }
      input:focus {
        border-color: var(--forest);
      }
      input[readonly] {
        color: var(--muted);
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
      }
      button:disabled {
        opacity: 0.6;
        cursor: not-allowed;
      }
      .banner.error {
        background: #fde8e8;
        color: #9b1c1c;
        padding: 0.75rem 1rem;
        border-radius: 8px;
        margin-bottom: 1rem;
      }
      .auth-link {
        text-align: center;
        margin-top: 1.25rem;
      }
      .auth-link a {
        color: var(--forest);
        font-weight: 700;
      }
    `,
  ],
})
export class InviteComponent implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly fb = inject(FormBuilder);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  protected readonly error = signal<string | null>(null);
  protected readonly loading = signal(false);
  protected readonly loadingPreview = signal(true);
  protected readonly ready = signal(false);

  private token: string | null = null;

  protected readonly form = this.fb.nonNullable.group({
    firstName: ['', Validators.required],
    lastName: ['', Validators.required],
    email: [{ value: '', disabled: true }],
    password: ['', [Validators.required, Validators.minLength(12)]],
    acceptTerms: [false, Validators.requiredTrue],
  });

  ngOnInit(): void {
    this.token = this.route.snapshot.queryParamMap.get('token');
    if (!this.token) {
      this.loadingPreview.set(false);
      this.error.set('Lien d’invitation incomplet.');
      return;
    }
    this.auth.previewInvitation(this.token).subscribe({
      next: (preview) => {
        this.form.patchValue({
          email: preview.email,
          firstName: preview.firstName ?? '',
          lastName: preview.lastName ?? '',
        });
        this.ready.set(true);
        this.loadingPreview.set(false);
      },
      error: () => {
        this.loadingPreview.set(false);
        this.error.set('Cette invitation est invalide, expirée ou déjà utilisée.');
      },
    });
  }

  protected submit(): void {
    if (!this.token || this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.error.set(null);
    const raw = this.form.getRawValue();
    this.auth
      .acceptInvitation({
        token: this.token,
        firstName: raw.firstName,
        lastName: raw.lastName,
        password: raw.password,
        acceptTerms: raw.acceptTerms,
      })
      .subscribe({
        next: () => {
          this.loading.set(false);
          void this.router.navigate(['/']);
        },
        error: (err) => {
          this.loading.set(false);
          this.error.set(
            err?.error?.title ||
              'Impossible de créer le compte. Réessayez ou demandez une nouvelle invitation.',
          );
        },
      });
  }
}
