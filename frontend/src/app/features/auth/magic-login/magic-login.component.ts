import { Component, inject, signal, OnInit } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth.service';

@Component({
  selector: 'app-magic-login',
  standalone: true,
  imports: [RouterLink],
  template: `
    <div class="auth-page">
      <div class="auth-card">
        <h1>Connexion par lien</h1>
        @if (message()) {
          <p class="banner" [class.error]="failed()" role="status">{{ message() }}</p>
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
      .banner.error {
        background: #fde8e8;
        padding: 0.75rem 1rem;
      }
      .auth-link a {
        color: var(--forest);
        font-weight: 700;
      }
    `,
  ],
})
export class MagicLoginComponent implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  protected readonly message = signal('Connexion en cours…');
  protected readonly failed = signal(false);

  ngOnInit(): void {
    const token = this.route.snapshot.queryParamMap.get('token');
    if (!token) {
      this.failed.set(true);
      this.message.set('Lien de connexion incomplet.');
      return;
    }
    this.auth.magicLogin(token).subscribe({
      next: () => void this.router.navigate(['/']),
      error: () => {
        this.failed.set(true);
        this.message.set('Ce lien est invalide, expiré ou déjà utilisé.');
      },
    });
  }
}
