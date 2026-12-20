// Annulation Stripe : réessayer le checkout ou revenir à la balade / au profil.
import { Component, OnInit, inject, signal, ChangeDetectionStrategy } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute, RouterLink } from '@angular/router';

interface BookingState {
  id: number;
  walkId: number;
  status: string;
}

interface MembershipState {
  id: number;
  planId: number;
}

@Component({
  selector: 'app-payment-cancel',
  standalone: true,
  imports: [RouterLink],
  template: `
    <div class="pay-page">
      <h1>Paiement annulé</h1>
      <p>Le paiement n’a pas été finalisé. Vous pouvez réessayer ou revenir en arrière.</p>
      @if (error()) {
        <p class="banner error" role="alert">{{ error() }}</p>
      }
      <div class="actions">
        <button type="button" class="btn-primary" [disabled]="paying()" (click)="retry()">
          {{ paying() ? 'Redirection…' : 'Réessayer' }}
        </button>
        @if (walkId(); as wid) {
          <a class="btn-ghost" [routerLink]="['/booking']" [queryParams]="{ walkId: wid }">
            Revenir à la balade
          </a>
        } @else {
          <a class="btn-ghost" routerLink="/profile">Revenir au profil</a>
        }
      </div>
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.Eager,
  styles: [
    `
      .pay-page {
        max-width: 520px;
        margin: 2rem auto;
        padding: 0 1rem;
      }
      h1 {
        font-family: var(--font-display);
        color: var(--forest-deep);
      }
      .banner.error {
        padding: 0.75rem 0.9rem;
        border-radius: var(--radius-sm);
        background: #fde8e8;
        color: var(--danger);
      }
      .actions {
        display: flex;
        gap: 0.6rem;
        flex-wrap: wrap;
        margin-top: 1rem;
      }
      .btn-primary,
      .btn-ghost {
        border-radius: var(--radius-pill);
        padding: 0.55rem 0.95rem;
        font-weight: 700;
        font-family: var(--font-display);
        text-decoration: none;
        display: inline-flex;
        align-items: center;
      }
      .btn-primary {
        border: none;
        background: var(--forest);
        color: var(--on-forest);
        cursor: pointer;
      }
      .btn-primary:disabled {
        opacity: 0.55;
        cursor: not-allowed;
      }
      .btn-ghost {
        border: 1px solid var(--line);
        color: var(--muted);
      }
    `,
  ],
})
export class PaymentCancelComponent implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly route = inject(ActivatedRoute);

  protected readonly paying = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly walkId = signal<number | null>(null);
  private bookingId: number | null = null;
  private membershipId: number | null = null;
  private planId: number | null = null;

  ngOnInit(): void {
    const booking = this.route.snapshot.queryParamMap.get('booking');
    const membership = this.route.snapshot.queryParamMap.get('membership');
    if (booking) {
      this.bookingId = Number(booking);
      this.http.get<BookingState>(`/api/bookings/${booking}`).subscribe({
        next: (row) => this.walkId.set(row.walkId),
        error: () => this.walkId.set(null),
      });
    }
    if (membership) {
      this.membershipId = Number(membership);
      this.http.get<MembershipState>(`/api/memberships/${membership}`).subscribe({
        next: (row) => {
          this.planId = row.planId;
        },
      });
    }
  }

  protected retry(): void {
    if (this.paying()) {
      return;
    }
    this.paying.set(true);
    this.error.set(null);
    if (this.bookingId != null) {
      this.http.post<{ url: string }>(`/api/bookings/${this.bookingId}/checkout`, {}).subscribe({
        next: (res) => this.redirect(res.url),
        error: (err: HttpErrorResponse) => this.fail(err),
      });
      return;
    }
    if (this.planId != null) {
      this.http.post<{ url: string }>('/api/memberships/checkout', { planId: this.planId }).subscribe({
        next: (res) => this.redirect(res.url),
        error: (err: HttpErrorResponse) => this.fail(err),
      });
      return;
    }
    this.paying.set(false);
    this.error.set('Impossible de relancer le paiement.');
  }

  protected redirect(url: string): void {
    window.location.assign(url);
  }

  private fail(err: HttpErrorResponse): void {
    this.paying.set(false);
    const detail = err.error && typeof err.error === 'object' ? err.error.detail || err.error.title : null;
    this.error.set(detail ? String(detail) : 'Paiement indisponible.');
  }
}
