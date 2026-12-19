import { Component, inject, signal, OnInit } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth.service';

@Component({
  selector: 'app-verify-email',
  standalone: true,
  imports: [RouterLink],
  template: `
    <div class="auth-page">
      <div class="auth-card">
        <h1>Vérification de l'e-mail</h1>
        @if (message()) {
          <p class="banner" [class.error]="failed()" [class.info]="!failed()" role="status">{{ message() }}</p>
        }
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
export class VerifyEmailComponent implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);

  protected readonly message = signal('Vérification en cours…');
  protected readonly failed = signal(false);

  ngOnInit(): void {
    const token = this.route.snapshot.queryParamMap.get('token');
    if (!token) {
      this.failed.set(true);
      this.message.set('Lien de vérification incomplet.');
      return;
    }
    this.auth.verifyEmail(token).subscribe({
      next: () => this.message.set('Votre e-mail est vérifié. Vous pouvez réserver et écrire.'),
      error: () => {
        this.failed.set(true);
        this.message.set('Ce lien est invalide, expiré ou déjà utilisé.');
      },
    });
  }
}
