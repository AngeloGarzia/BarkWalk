// Retour Stripe : n'affirme rien tant que le webhook n'a pas confirmé.
import { Component, OnDestroy, OnInit, inject, signal, ChangeDetectionStrategy } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { ActivatedRoute, RouterLink } from '@angular/router';

interface BookingState {
  id: number;
  status: string;
  walkId: number;
}

interface MembershipState {
  id: number;
  status: string;
  planId: number;
}

@Component({
  selector: 'app-payment-success',
  standalone: true,
  imports: [RouterLink],
  template: `
    <div class="pay-page">
      <h1>Paiement</h1>
      @if (message(); as text) {
        <p class="banner" role="status">{{ text }}</p>
      }
      <p>
        <a routerLink="/booking">Mes réservations</a>
        ·
        <a routerLink="/profile">Mon profil</a>
      </p>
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
      .banner {
        padding: 0.75rem 0.9rem;
        border-radius: var(--radius-sm);
        background: #e8f2e8;
        color: var(--forest);
      }
      a {
        color: var(--forest);
        font-weight: 700;
      }
    `,
  ],
})
export class PaymentSuccessComponent implements OnInit, OnDestroy {
  private readonly http = inject(HttpClient);
  private readonly route = inject(ActivatedRoute);

  protected readonly message = signal('Vérification du paiement…');
  private timer: ReturnType<typeof setInterval> | null = null;
  private startedAt = 0;

  ngOnInit(): void {
    this.startedAt = Date.now();
    this.poll();
    this.timer = setInterval(() => this.poll(), 2000);
  }

  ngOnDestroy(): void {
    this.stop();
  }

  private poll(): void {
    const bookingId = this.route.snapshot.queryParamMap.get('booking');
    const membershipId = this.route.snapshot.queryParamMap.get('membership');
    if (bookingId) {
      this.http.get<BookingState>(`/api/bookings/${bookingId}`).subscribe({
        next: (booking) => {
          if (booking.status === 'CONFIRMED') {
            this.message.set('Paiement reçu');
            this.stop();
            return;
          }
          this.maybeTimeout();
        },
        error: () => this.maybeTimeout(),
      });
      return;
    }
    if (membershipId) {
      this.http.get<MembershipState>(`/api/memberships/${membershipId}`).subscribe({
        next: (membership) => {
          if (membership.status === 'ACTIVE') {
            this.message.set('Paiement reçu');
            this.stop();
            return;
          }
          this.maybeTimeout();
        },
        error: () => this.maybeTimeout(),
      });
      return;
    }
    this.message.set('Paiement en cours de validation');
    this.stop();
  }

  private maybeTimeout(): void {
    if (Date.now() - this.startedAt >= 30000) {
      this.message.set('Paiement en cours de validation');
      this.stop();
    }
  }

  private stop(): void {
    if (this.timer != null) {
      clearInterval(this.timer);
      this.timer = null;
    }
  }
}
