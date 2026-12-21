// Compte les approbations admin encore en attente, pour l'alerte du menu Profil.
import { HttpClient } from '@angular/common/http';
import { Injectable, OnDestroy, effect, inject, signal } from '@angular/core';
import { Subscription, catchError, of, switchMap, timer } from 'rxjs';
import { AuthService } from './auth.service';

export interface PendingApprovals {
  dogs: number;
  profiles: number;
  total: number;
}

@Injectable({ providedIn: 'root' })
export class AdminApprovalReminderService implements OnDestroy {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);

  readonly pending = signal<PendingApprovals>({ dogs: 0, profiles: 0, total: 0 });
  readonly pendingCount = signal(0);

  private sub?: Subscription;

  constructor() {
    effect(() => {
      this.auth.loggedIn();
      this.auth.roles();
      this.refresh();
    });
    this.sub = timer(60_000, 60_000)
      .pipe(switchMap(() => this.load()))
      .subscribe((pending) => this.apply(pending));
  }

  refresh(): void {
    this.load().subscribe((pending) => this.apply(pending));
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  private load() {
    if (!this.auth.loggedIn() || !this.auth.isAdmin()) {
      return of({ dogs: 0, profiles: 0, total: 0 } satisfies PendingApprovals);
    }
    return this.http.get<PendingApprovals>('/api/admin/approvals').pipe(
      catchError(() => of({ dogs: 0, profiles: 0, total: 0 } satisfies PendingApprovals)),
    );
  }

  private apply(pending: PendingApprovals): void {
    const dogs = pending?.dogs ?? 0;
    const profiles = pending?.profiles ?? 0;
    const total = pending?.total ?? dogs + profiles;
    this.pending.set({ dogs, profiles, total });
    this.pendingCount.set(total);
  }
}
