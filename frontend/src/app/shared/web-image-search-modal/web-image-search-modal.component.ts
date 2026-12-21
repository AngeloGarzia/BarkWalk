// Modale de recherche d'images web (Wikimedia Commons) pour les photos d'accroche.
import {
  ChangeDetectionStrategy,
  Component,
  EventEmitter,
  Input,
  OnInit,
  Output,
  inject,
  signal,
} from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { AuthService } from '../../core/auth.service';
export interface ImportedPhoto {
  id: number;
  url: string;
  sortOrder: number;
  author?: string | null;
  licenseShortName?: string | null;
  licenseUrl?: string | null;
  sourceUrl?: string | null;
}

export interface WebImageHit {
  pageTitle: string;
  title: string;
  thumbUrl: string;
  license?: string | null;
  artist?: string | null;
}

@Component({
  selector: 'app-web-image-search-modal',
  standalone: true,
  template: `
    <div class="web-overlay" role="presentation" (click)="onBackdrop($event)">
      <div
        class="web-panel"
        role="dialog"
        aria-modal="true"
        aria-labelledby="web-image-title"
        (click)="$event.stopPropagation()"
      >
        <header class="web-head">
          <h3 id="web-image-title">Images du web</h3>
          <button type="button" class="close" (click)="closed.emit()" aria-label="Fermer">×</button>
        </header>
        <p class="attr">Images libres Wikimedia Commons. Cliquez pour ajouter à la balade.</p>

        <form class="search" (submit)="onSubmit($event)">
          <input
            type="search"
            [value]="query()"
            (input)="onQuery($event)"
            placeholder="Rechercher une image…"
            maxlength="80"
            aria-label="Recherche d'images"
          />
          <button type="submit" class="pick" [disabled]="searching() || importing()">Rechercher</button>
        </form>

        @if (error()) {
          <p class="banner error" role="alert">{{ error() }}</p>
        }

        @if (searching()) {
          <p class="status">Recherche…</p>
        } @else if (results().length === 0 && searched()) {
          <p class="status">Aucune image trouvée.</p>
        } @else {
          <ul class="grid">
            @for (hit of results(); track hit.pageTitle) {
              <li>
                <button
                  type="button"
                  class="hit"
                  (click)="importHit(hit)"
                  [disabled]="importing() || remaining <= 0"
                  [attr.aria-label]="'Ajouter ' + hit.title"
                >
                  <img [src]="thumbSrc(hit)" [alt]="hit.title" />
                  <span class="caption">{{ hit.title }}</span>
                  @if (hit.license) {
                    <span class="license">{{ hit.license }}</span>
                  }
                </button>
              </li>
            }
          </ul>
        }

        @if (importing()) {
          <p class="status">Ajout de l'image…</p>
        }
      </div>
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.Eager,
  styles: [
    `
      .web-overlay {
        position: fixed;
        inset: 0;
        z-index: 90;
        background: rgba(20, 24, 20, 0.72);
        display: grid;
        place-items: center;
        padding: 1rem;
      }
      .web-panel {
        width: min(40rem, 100%);
        max-height: min(88vh, 42rem);
        overflow: auto;
        background: var(--surface, #fff);
        border-radius: var(--radius-md);
        padding: 0.85rem 0.9rem 1rem;
        box-shadow: var(--shadow-md, var(--shadow-sm));
        display: flex;
        flex-direction: column;
        gap: 0.65rem;
      }
      .web-head {
        display: flex;
        justify-content: space-between;
        align-items: center;
      }
      h3 {
        margin: 0;
        font-size: 1rem;
        color: var(--forest-deep);
        font-family: var(--font-display);
      }
      .close {
        border: none;
        background: transparent;
        font-size: 1.4rem;
        line-height: 1;
        cursor: pointer;
        color: var(--muted);
      }
      .attr,
      .status {
        margin: 0;
        font-size: 0.78rem;
        color: var(--muted);
      }
      .search {
        display: flex;
        gap: 0.45rem;
      }
      .search input {
        flex: 1;
        min-width: 0;
        padding: 0.45rem 0.6rem;
        border: 1px solid var(--line);
        border-radius: var(--radius-sm);
        font: inherit;
        background: var(--bg, #fff);
        color: inherit;
      }
      .pick {
        border: none;
        border-radius: var(--radius-pill);
        background: var(--forest);
        color: var(--on-forest);
        font-size: 0.78rem;
        font-weight: 700;
        padding: 0.4rem 0.85rem;
        cursor: pointer;
        font-family: inherit;
      }
      .pick:disabled {
        opacity: 0.55;
        cursor: not-allowed;
      }
      .grid {
        list-style: none;
        margin: 0;
        padding: 0;
        display: grid;
        grid-template-columns: repeat(3, 1fr);
        gap: 0.5rem;
      }
      .hit {
        width: 100%;
        border: 1px solid var(--line);
        border-radius: var(--radius-sm);
        background: var(--bg);
        padding: 0;
        overflow: hidden;
        cursor: pointer;
        text-align: left;
        font: inherit;
        color: inherit;
      }
      .hit:disabled {
        opacity: 0.55;
        cursor: not-allowed;
      }
      .hit img {
        width: 100%;
        aspect-ratio: 1;
        object-fit: cover;
        display: block;
        background: #ddd;
      }
      .caption,
      .license {
        display: block;
        padding: 0.25rem 0.35rem 0;
        font-size: 0.68rem;
        line-height: 1.25;
      }
      .license {
        padding-bottom: 0.35rem;
        color: var(--muted);
      }
      .banner.error {
        background: #fde8e8;
        color: var(--danger);
        padding: 0.5rem 0.7rem;
        border-radius: var(--radius-sm);
        font-size: 0.82rem;
        margin: 0;
      }
    `,
  ],
})
export class WebImageSearchModalComponent implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);

  @Input() initialQuery = 'balade chien parc';
  @Input({ required: true }) importUrl!: string;
  @Input() remaining = 1;

  @Output() readonly picked = new EventEmitter<ImportedPhoto>();
  @Output() readonly closed = new EventEmitter<void>();

  protected readonly query = signal('');
  protected readonly results = signal<WebImageHit[]>([]);
  protected readonly searching = signal(false);
  protected readonly importing = signal(false);
  protected readonly searched = signal(false);
  protected readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.query.set(this.initialQuery?.trim() || 'balade chien parc');
    this.search();
  }

  protected onQuery(event: Event): void {
    this.query.set((event.target as HTMLInputElement).value);
  }

  protected onSubmit(event: Event): void {
    event.preventDefault();
    this.search();
  }

  protected onBackdrop(event: Event): void {
    event.stopPropagation();
    this.closed.emit();
  }

  // Les vignettes passent par l'API pour s'afficher même si le navigateur bloque Wikimedia.
  protected thumbSrc(hit: WebImageHit): string {
    const raw = hit.thumbUrl?.trim() ?? '';
    if (!raw) {
      return '';
    }
    if (raw.startsWith('/api/web-images/thumb?')) {
      return raw;
    }
    return '/api/web-images/thumb?url=' + encodeURIComponent(raw);
  }

  protected search(): void {
    const q = this.query().trim();
    if (q.length < 2) {
      this.error.set('Saisissez au moins 2 caractères');
      return;
    }
    this.searching.set(true);
    this.error.set(null);
    this.auth.ensureFreshAccessToken().subscribe((ok) => {
      if (!ok) {
        this.searching.set(false);
        this.error.set('Session expirée — reconnectez-vous pour chercher une image.');
        return;
      }
      this.http
        .get<WebImageHit[]>('/api/web-images', { params: new HttpParams().set('q', q) })
        .subscribe({
          next: (hits) => {
            this.results.set(hits ?? []);
            this.searched.set(true);
            this.searching.set(false);
          },
          error: (err: HttpErrorResponse) => {
            this.searching.set(false);
            this.searched.set(true);
            this.error.set(this.errorMessage(err, 'Recherche impossible'));
          },
        });
    });
  }

  protected importHit(hit: WebImageHit): void {
    if (this.importing() || this.remaining <= 0) {
      return;
    }
    this.importing.set(true);
    this.error.set(null);
    this.auth.ensureFreshAccessToken().subscribe((ok) => {
      if (!ok) {
        this.importing.set(false);
        this.error.set('Session expirée — reconnectez-vous pour ajouter l’image.');
        return;
      }
      this.http
        .post<ImportedPhoto>(this.importUrl, { pageTitle: hit.pageTitle, consentConfirmed: true })
        .subscribe({
        next: (photo) => {
          this.importing.set(false);
          this.picked.emit(photo);
        },
        error: (err: HttpErrorResponse) => {
          this.importing.set(false);
          this.error.set(this.errorMessage(err, 'Ajout impossible'));
        },
      });
    });
  }

  private errorMessage(err: HttpErrorResponse, fallback: string): string {
    const body = err?.error;
    if (body && typeof body === 'object') {
      const detail = body.detail || body.title || body.message;
      if (typeof detail === 'string' && detail.trim()) {
        return detail;
      }
    }
    return fallback;
  }
}
