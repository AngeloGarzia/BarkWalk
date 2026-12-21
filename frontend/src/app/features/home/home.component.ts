// Accueil POC : marque, salutation, prochaine balade, liste de la semaine + carte France.
import {
  AfterViewInit,
  ChangeDetectorRef,
  Component,
  ElementRef,
  OnDestroy,
  OnInit,
  ViewChild,
  computed,
  inject,
  signal,
  ChangeDetectionStrategy
} from '@angular/core';
import { DatePipe } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import {
  LngLatBounds,
  Map as MapLibreMap,
  Marker,
  NavigationControl,
  Popup,
  setWorkerUrl,
} from 'maplibre-gl';
import { AuthService } from '../../core/auth.service';
import { bookingStatusLabel, homeRoleBadge, walkTypeLabel } from '../../shared/labels';
import { basemapStyle } from '../../shared/map/basemap-style';
import { WalkDifficultyBarComponent } from '../../shared/walk-difficulty-bar/walk-difficulty-bar.component';
import { WalkParticipantsComponent } from '../../shared/walk-participants/walk-participants.component';
import { PhotoCreditComponent } from '../../shared/photo-credit/photo-credit.component';
import { WalkRouteBadgeComponent } from '../../shared/walk-route-badge/walk-route-badge.component';
import { BrandLogoComponent } from '../../shared/brand-logo/brand-logo.component';

export interface WalkPin {
  id: number;
  title: string;
  description: string;
  walkType: string;
  cityId: number;
  cityName: string | null;
  meetingPointName: string | null;
  meetingPointAddress: string | null;
  lat: number | null;
  lng: number | null;
  durationMinutes: number;
  elevationGainM?: number;
  terrainType?: string;
  difficultyLevel?: number;
  organizerDisplayName?: string | null;
  promoPhotoUrls?: string[] | null;
  promoPhotoAuthor?: string | null;
  promoPhotoLicenseShortName?: string | null;
  promoPhotoLicenseUrl?: string | null;
  promoPhotoSourceUrl?: string | null;
  recycledFromWalkId?: number | null;
  galleryCount?: number;
  priceCents: number;
  nonMemberPriceCents: number | null;
  capacity: number;
  bookedCount: number;
  startsAt: string;
  status: string;
  routeGeojson?: { type: string; coordinates: [number, number][] } | string | null;
  participantDisplayNames?: string[] | null;
  participantDogs?: { dogId: number; name: string; avatarKey?: string | null }[] | null;
}

interface UserProfileLite {
  firstName: string;
  lastName: string;
  roles: string[];
}

interface RateableWalk {
  walkId: number;
  walkTitle?: string | null;
  startsAt?: string | null;
  canRate: boolean;
}

type WalkFilter = 'ALL' | 'GUIDED' | 'INDEP';

interface HomeBooking {
  id: number;
  walkId: number;
  dogId: number;
  status: string;
  walkTitle?: string | null;
  walkType?: string | null;
  startsAt?: string | null;
  cityName?: string | null;
  dogName?: string | null;
  organizerDisplayName?: string | null;
  participantDisplayName?: string | null;
  paymentRequired: boolean;
  trial: boolean;
}

@Component({
  selector: 'app-home',
  standalone: true,
  imports: [
    RouterLink,
    DatePipe,
    WalkDifficultyBarComponent,
    WalkRouteBadgeComponent,
    WalkParticipantsComponent,
    BrandLogoComponent,
    PhotoCreditComponent,
  ],
  template: `
    <div class="home">
      <section class="hero" aria-labelledby="home-hello">
        <div class="hero-top">
          <a routerLink="/" class="hero-brand" aria-label="Bark & Walk — accueil">
            <app-brand-logo [stacked]="true" />
          </a>
          @if (loggedIn()) {
            <span class="member-pill" [attr.data-role]="membershipRole()">{{ membershipLabel() }}</span>
          } @else {
            <a routerLink="/login" class="login-link">Connexion</a>
          }
        </div>
        <h1 id="home-hello">{{ greetingTitle() }}</h1>
        <p class="hero-lead">{{ greetingLead() }}</p>
      </section>

      <div class="home-body">
      @if (nextWalk(); as walk) {
        <article
          class="next-walk"
          [class.is-pulse]="pulsedWalkId() === walk.id"
          [attr.data-walk-id]="walk.id"
        >
          @if (walk.participantDogs?.length) {
            <div class="next-avatars">
              <app-walk-participants [dogs]="walk.participantDogs" />
            </div>
          }
          <h2>
            {{ walk.title }}
            <app-walk-route-badge [routeGeojson]="walk.routeGeojson" />
          </h2>
          <p class="next-when">{{ nextWalkWhen(walk) }}</p>
          <div class="next-actions">
            <a
              class="bw-btn bw-btn-primary next-cta"
              [routerLink]="['/booking']"
              [queryParams]="{ walkId: walk.id }"
            >
              Voir la balade
            </a>
            <a
              class="msg-btn"
              [routerLink]="loggedIn() ? '/messaging' : '/login'"
              aria-label="Messages"
            >
              <svg viewBox="0 0 24 24" aria-hidden="true">
                <path
                  d="M5 6h14a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1H9l-4 3v-3H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1Z"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="1.8"
                  stroke-linejoin="round"
                />
              </svg>
            </a>
          </div>
        </article>
      }

      @if (rateableWalk(); as pending) {
        <a class="review-card" routerLink="/booking">
          <div class="review-avatars" aria-hidden="true">
            <img src="/dog-avatars/02.svg" alt="" />
            <img src="/dog-avatars/01.svg" alt="" />
          </div>
          <div>
            <p class="review-title">{{ reviewTitle(pending) }}</p>
            <p class="review-lead">Note la balade et tes compagnons</p>
          </div>
          <span class="review-go" aria-hidden="true">›</span>
        </a>
      }

      <section class="week" aria-labelledby="week-title">
        <div class="week-head">
          <h2 id="week-title">Balades{{ weekCity() ? ' à ' + weekCity() : '' }}</h2>
          @if (canOrganize()) {
            <a routerLink="/catalog" class="organise-btn">+ Organiser</a>
          } @else {
            <a routerLink="/catalog" class="see-all">Voir tout</a>
          }
        </div>
        <div class="type-filters" role="group" aria-label="Filtrer les balades">
          <button type="button" class="type-chip" [class.active]="typeFilter() === 'ALL'" (click)="typeFilter.set('ALL')">
            Tout
          </button>
          <button
            type="button"
            class="type-chip"
            [class.active]="typeFilter() === 'GUIDED'"
            (click)="typeFilter.set('GUIDED')"
          >
            Encadrées
          </button>
          <button
            type="button"
            class="type-chip"
            [class.active]="typeFilter() === 'INDEP'"
            (click)="typeFilter.set('INDEP')"
          >
            Indépendants
          </button>
        </div>

        @if (loading()) {
          <p class="state muted">Chargement des balades…</p>
        } @else if (error()) {
          <p class="state error">{{ error() }}</p>
        } @else if (weekWalks().length === 0) {
          <p class="state muted">
            @if (query().trim()) {
              Aucune balade ne correspond à « {{ query().trim() }} ».
            } @else {
              Aucune balade publiée pour le moment.
            }
          </p>
        } @else {
          <ul class="week-list">
            @for (walk of weekWalks(); track walk.id) {
              <li>
                <a
                  class="bw-card walk-row"
                  [class.is-pulse]="pulsedWalkId() === walk.id"
                  [attr.data-walk-id]="walk.id"
                  [routerLink]="['/booking']"
                  [queryParams]="{ walkId: walk.id }"
                >
                  <div class="row-badges">
                    <span class="bw-pill" [class]="typePillClass(walk.walkType)">{{ typeLabel(walk.walkType) }}</span>
                    <span class="bw-pill bw-pill-soft">{{ energyHint(walk.durationMinutes) }}</span>
                    @if (walk.difficultyLevel) {
                      <span class="bw-pill bw-pill-soft bw-pill-diff">
                        <app-walk-difficulty-bar [level]="walk.difficultyLevel" />
                      </span>
                    }
                  </div>
                  @if (walk.promoPhotoUrls?.[0]; as thumb) {
                    <img class="walk-thumb" [src]="thumb" [alt]="walk.title" />
                    <app-photo-credit
                      [author]="walk.promoPhotoAuthor"
                      [licenseShortName]="walk.promoPhotoLicenseShortName"
                      [licenseUrl]="walk.promoPhotoLicenseUrl"
                      [sourceUrl]="walk.promoPhotoSourceUrl"
                    />
                  }
                  <h3>
                    {{ walk.title }}
                    <app-walk-route-badge [routeGeojson]="walk.routeGeojson" />
                  </h3>
                  <p class="row-meta">
                    @if (walk.organizerDisplayName) {
                      {{ walk.organizerDisplayName }} ·
                    }
                    {{ walk.startsAt | date: "EEE d MMM · HH:mm" }}
                    · {{ formatDuration(walk.durationMinutes) }}
                    @if (walk.cityName) {
                      · {{ walk.cityName }}
                    }
                  </p>
                  <div class="row-foot">
                    <span class="price-hint">{{ priceLabel(walk) }}</span>
                    <span class="seats" [class.tight]="remaining(walk) <= 3">{{ seatsLeft(walk) }}</span>
                  </div>
                  <app-walk-participants
                    [dogs]="walk.participantDogs"
                    [names]="walk.participantDisplayNames"
                  />
                </a>
              </li>
            }
          </ul>
        }
      </section>

      @if (loggedIn() && myUpcomingBookings().length > 0) {
        <section class="my-bookings" aria-labelledby="my-bookings-title">
          <div class="week-head">
            <h2 id="my-bookings-title">Je participe</h2>
            <a routerLink="/booking" class="see-all">Réservations</a>
          </div>
          <ul class="booked-list">
            @for (b of myUpcomingBookings(); track b.id) {
              <li>
                <a class="bw-card booked-tile" routerLink="/booking">
                  <div class="booked-top">
                    <p class="booked-when">
                      @if (b.startsAt) {
                        {{ b.startsAt | date: 'EEEE d MMM · HH:mm' }}
                      } @else {
                        Date à confirmer
                      }
                    </p>
                    @if (b.startsAt) {
                      <span class="bw-pill bw-pill-urgent">{{ daysUntilLabel(b.startsAt) }}</span>
                    }
                  </div>
                  <h3>{{ b.walkTitle || 'Balade #' + b.walkId }}</h3>
                  <p class="booked-meta">
                    @if (b.participantDisplayName) {
                      {{ b.participantDisplayName }} ·
                    }
                    {{ b.dogName || 'Chien' }}
                    @if (b.organizerDisplayName) {
                      · avec {{ b.organizerDisplayName }}
                    }
                    @if (b.cityName) {
                      · {{ b.cityName }}
                    }
                    · {{ bookingStatusShort(b.status) }}
                  </p>
                </a>
              </li>
            }
          </ul>
        </section>
      }

      <label class="bw-search" aria-label="Rechercher une balade ou une ville">
        <svg viewBox="0 0 24 24" width="18" height="18" aria-hidden="true">
          <circle cx="11" cy="11" r="6.5" fill="none" stroke="currentColor" stroke-width="1.8" />
          <path d="m16 16 3.5 3.5" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
        </svg>
        <input
          type="search"
          placeholder="Balade, ville, quartier…"
          [value]="query()"
          (input)="onQuery($event)"
        />
      </label>

      <section class="map-block" aria-label="Carte des balades en France">
        <div class="map-head">
          <h2>Sur la carte</h2>
          <p class="muted">
            @if (mapFocusLabel(); as label) {
              {{ label }}
            } @else {
              Vue France des balades publiées
            }
          </p>
        </div>
        @if (query().trim()) {
          <button type="button" class="clear-city" (click)="clearQuery()">Toute la France</button>
        }
        <div class="map-frame">
          <div #mapContainer class="map" role="presentation"></div>
          @if (loading()) {
            <p class="map-status">Chargement…</p>
          } @else if (pinCount() === 0 && !error()) {
            <p class="map-status">Aucun pin géolocalisé</p>
          }
        </div>
      </section>
      </div>
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.Eager,
  styles: [
    `
      .home {
        width: min(100%, 28rem);
        margin: 0 auto;
        padding: 0 0 1.5rem;
        display: flex;
        flex-direction: column;
      }

      .hero {
        background: var(--forest);
        color: var(--logo-cream);
        padding: calc(1rem + env(safe-area-inset-top, 0px)) 1.15rem 3.4rem;
      }

      .hero-top {
        display: flex;
        align-items: flex-start;
        justify-content: space-between;
        gap: 0.75rem;
        margin-bottom: 1.15rem;
      }

      .hero-brand {
        text-decoration: none;
      }

      .member-pill {
        display: inline-flex;
        align-items: center;
        padding: 0.38rem 0.75rem;
        border-radius: var(--radius-pill);
        background: var(--forest-pill);
        color: var(--logo-cream);
        font-size: 0.75rem;
        font-weight: 800;
        white-space: nowrap;
        max-width: 11.5rem;
        overflow: hidden;
        text-overflow: ellipsis;
      }

      .member-pill[data-role='USER'] {
        background: #5c6b58;
      }

      .member-pill[data-role='MEMBER'] {
        background: #4b7750;
      }

      .member-pill[data-role='COMMUNITY_ORG'] {
        background: #2c6b66;
      }

      .member-pill[data-role='WALKER_STAFF'] {
        background: #b86a12;
      }

      .member-pill[data-role='WALKER_INDEP'] {
        background: #c45a16;
      }

      .member-pill[data-role='ADMIN'] {
        background: #3f4d86;
      }

      .hero h1 {
        margin: 0 0 0.35rem;
        font-size: clamp(1.85rem, 8vw, 2.25rem);
        color: #fff;
        line-height: 1.05;
      }

      .hero-lead {
        margin: 0;
        max-width: 14rem;
        color: color-mix(in srgb, #fff 88%, transparent);
        font-size: 0.98rem;
        line-height: 1.35;
      }

      .home-body {
        display: flex;
        flex-direction: column;
        gap: 1rem;
        padding: 0 1rem;
        margin-top: -2.1rem;
      }

      .login-link {
        font-size: 0.82rem;
        font-weight: 800;
        color: var(--forest);
        text-decoration: none;
        padding: 0.4rem 0.75rem;
        border-radius: var(--radius-pill);
        background: #fff;
      }

      .my-bookings {
        animation: rise 0.5s ease 0.07s both;
      }

      .booked-list {
        list-style: none;
        margin: 0;
        padding: 0;
        display: flex;
        flex-direction: column;
        gap: 0.65rem;
      }

      .booked-tile {
        display: block;
        text-decoration: none;
        transition:
          transform 0.18s ease,
          box-shadow 0.18s ease;
        border-left: 4px solid var(--cta);
        border-radius: var(--radius-lg);
        box-shadow: var(--shadow-sm);
        background: var(--surface);
      }

      .booked-tile:hover {
        transform: translateY(-2px);
        box-shadow: var(--shadow-md);
      }

      .booked-top {
        display: flex;
        justify-content: space-between;
        align-items: flex-start;
        gap: 0.65rem;
        margin-bottom: 0.4rem;
      }

      .booked-when {
        margin: 0;
        font-size: 0.84rem;
        color: var(--muted);
        text-transform: capitalize;
        font-weight: 600;
      }

      .booked-tile h3 {
        margin: 0 0 0.3rem;
        font-size: 1.05rem;
        line-height: 1.25;
        color: var(--forest-deep);
        font-family: var(--font-display);
      }

      .booked-meta {
        margin: 0;
        font-size: 0.82rem;
        color: var(--muted);
      }

      .bw-search {
        display: flex;
        align-items: center;
        gap: 0.65rem;
        width: 100%;
        min-height: 2.9rem;
        padding: 0.55rem 1.05rem;
        background: var(--surface);
        border: 1px solid color-mix(in srgb, var(--line) 85%, transparent);
        border-radius: var(--radius-pill);
        box-shadow: var(--shadow-sm);
        color: var(--muted);
        font-size: 0.92rem;
        animation: rise 0.5s ease 0.08s both;
      }

      .bw-search:focus-within {
        border-color: var(--forest);
        box-shadow: 0 0 0 3px color-mix(in srgb, var(--forest) 16%, transparent);
      }

      .bw-search input {
        flex: 1;
        appearance: none;
        -webkit-appearance: none;
        border: none;
        outline: none;
        background: transparent;
        color: var(--ink);
        font-family: var(--font-body);
        font-size: 0.92rem;
        min-width: 0;
        padding: 0;
      }

      .bw-search input::placeholder {
        color: #8f988c;
      }

      .bw-search input::-webkit-search-decoration,
      .bw-search input::-webkit-search-cancel-button,
      .bw-search input::-webkit-search-results-button,
      .bw-search input::-webkit-search-results-decoration {
        -webkit-appearance: none;
      }

      .next-walk {
        position: relative;
        background: #fff;
        border-radius: var(--radius-lg);
        box-shadow: 0 14px 30px rgba(28, 58, 34, 0.12);
        padding: 1.7rem 1.15rem 1.15rem;
        animation: rise 0.55s ease 0.1s both;
      }

      .next-avatars {
        position: absolute;
        top: -1.15rem;
        right: 1rem;
      }

      .next-avatars ::ng-deep .participants {
        margin-top: 0;
      }

      .next-when {
        margin: 0 0 1rem;
        font-size: 0.92rem;
        font-weight: 700;
        color: var(--forest);
      }

      .next-walk h2 {
        margin: 0 0 0.45rem;
        font-size: 1.45rem;
        line-height: 1.15;
        color: var(--ink);
        display: flex;
        align-items: center;
        gap: 0.4rem;
        flex-wrap: wrap;
      }

      .next-actions {
        display: flex;
        align-items: center;
        gap: 0.7rem;
      }

      .next-cta {
        flex: 1;
        text-decoration: none;
      }

      .msg-btn {
        width: 3rem;
        height: 3rem;
        border-radius: 50%;
        border: 1.5px solid var(--line);
        background: #fff;
        color: var(--forest);
        display: grid;
        place-items: center;
        flex-shrink: 0;
      }

      .msg-btn svg {
        width: 1.2rem;
        height: 1.2rem;
      }

      .review-card {
        display: grid;
        grid-template-columns: auto 1fr auto;
        gap: 0.75rem;
        align-items: center;
        padding: 0.95rem 1rem;
        border-radius: var(--radius-lg);
        background: var(--surface-warm);
        text-decoration: none;
        color: #8a4b16;
      }

      .review-avatars {
        display: flex;
      }

      .review-avatars img {
        width: 2rem;
        height: 2rem;
      }

      .review-avatars img + img {
        margin-left: -0.45rem;
      }

      .review-title {
        margin: 0;
        font-family: var(--font-display);
        font-weight: 800;
        font-size: 0.98rem;
        line-height: 1.25;
      }

      .review-lead {
        margin: 0.15rem 0 0;
        font-size: 0.8rem;
        color: #9a6230;
      }

      .review-go {
        font-size: 1.4rem;
        font-weight: 700;
      }

      .organise-btn {
        display: inline-flex;
        align-items: center;
        padding: 0.4rem 0.85rem;
        border-radius: var(--radius-pill);
        background: #fff;
        color: var(--forest-deep);
        font-weight: 800;
        font-size: 0.88rem;
        text-decoration: none;
        box-shadow: var(--shadow-sm);
      }

      .type-filters {
        display: flex;
        flex-wrap: wrap;
        gap: 0.45rem;
        margin: 0 0 0.85rem;
      }

      .type-chip {
        border: none;
        border-radius: var(--radius-pill);
        padding: 0.48rem 0.95rem;
        background: #fff;
        color: var(--ink);
        font: inherit;
        font-weight: 800;
        font-size: 0.88rem;
        cursor: pointer;
      }

      .type-chip.active {
        background: var(--forest);
        color: #fff;
      }

      .week-head {
        display: flex;
        align-items: baseline;
        justify-content: space-between;
        gap: 0.75rem;
        margin-bottom: 0.75rem;
      }

      .week-head h2 {
        margin: 0;
        font-size: 1.1rem;
      }

      .see-all {
        color: var(--forest);
        font-weight: 700;
        font-size: 0.88rem;
      }

      .week-list {
        list-style: none;
        margin: 0;
        padding: 0;
        display: flex;
        flex-direction: column;
        gap: 0.75rem;
      }

      .walk-row {
        display: block;
        text-decoration: none;
        transition:
          transform 0.18s ease,
          box-shadow 0.18s ease;
        border-radius: var(--radius-lg);
      }
      .walk-thumb {
        width: 100%;
        max-height: 8rem;
        object-fit: cover;
        border-radius: calc(var(--radius-md) - 2px);
        margin: 0 0 0.65rem;
        background: var(--bg);
        box-shadow: inset 0 0 0 1px rgba(28, 58, 34, 0.06);
      }

      .walk-row:hover {
        transform: translateY(-2px);
        box-shadow: var(--shadow-md);
      }

      .next-walk.is-pulse,
      .walk-row.is-pulse {
        animation: walk-tile-pulse 1.7s ease-in-out 3;
        border-color: var(--forest);
      }

      @keyframes walk-tile-pulse {
        0%,
        100% {
          box-shadow: var(--shadow-sm);
          filter: brightness(1);
        }
        50% {
          box-shadow:
            0 0 0 3px rgba(42, 90, 48, 0.24),
            0 12px 30px rgba(28, 58, 34, 0.2);
          filter: brightness(1.04);
        }
      }

      .row-badges {
        display: flex;
        flex-wrap: wrap;
        gap: 0.35rem;
        margin-bottom: 0.45rem;
      }

      .walk-row h3 {
        margin: 0 0 0.35rem;
        font-size: 1.02rem;
        line-height: 1.25;
        color: var(--forest-deep);
        display: flex;
        align-items: center;
        gap: 0.35rem;
        flex-wrap: wrap;
      }

      .row-meta {
        margin: 0 0 0.7rem;
        color: var(--muted);
        font-size: 0.84rem;
        text-transform: capitalize;
      }

      .row-foot {
        display: flex;
        justify-content: space-between;
        gap: 0.75rem;
        font-size: 0.82rem;
        font-weight: 600;
      }

      .price-hint {
        color: var(--forest);
      }

      .seats {
        color: var(--muted);
      }

      .seats.tight {
        color: var(--warn);
      }

      .state {
        margin: 0;
        padding: 0.75rem 0.25rem;
        font-size: 0.92rem;
      }

      .state.error {
        color: var(--danger);
      }

      .map-block {
        margin-top: 0.25rem;
        animation: rise 0.55s ease 0.12s both;
      }

      .map-head h2 {
        margin: 0 0 0.15rem;
        font-size: 1.1rem;
      }

      .map-head .muted {
        margin: 0 0 0.55rem;
        font-size: 0.85rem;
      }

      .clear-city {
        display: inline-block;
        margin: 0 0 0.55rem;
        border: none;
        background: transparent;
        color: var(--forest);
        font: inherit;
        font-size: 0.82rem;
        font-weight: 700;
        cursor: pointer;
        padding: 0;
        text-decoration: underline;
        text-underline-offset: 2px;
      }

      .map-frame {
        position: relative;
        height: min(36dvh, 14rem);
        border-radius: var(--radius-md);
        overflow: hidden;
        border: 1px solid var(--line);
        background: #e4ece3;
        isolation: isolate;
      }

      .map {
        position: absolute;
        inset: 0;
      }

      .map-status {
        position: absolute;
        z-index: 2;
        left: 50%;
        bottom: 0.65rem;
        transform: translateX(-50%);
        margin: 0;
        padding: 0.4rem 0.75rem;
        border-radius: var(--radius-pill);
        background: rgba(31, 61, 34, 0.88);
        color: #f7f5ef;
        font-size: 0.78rem;
        white-space: nowrap;
      }

      :host ::ng-deep .bw-marker {
        width: 22px;
        height: 22px;
        border-radius: 50% 50% 50% 0;
        background: var(--forest);
        border: 2px solid #fff;
        box-shadow: 0 2px 8px rgba(31, 61, 34, 0.35);
        transform: rotate(-45deg);
        cursor: pointer;
      }

      :host ::ng-deep .bw-marker.is-active {
        background: var(--cta);
        transform: rotate(-45deg) scale(1.15);
      }

      :host ::ng-deep .maplibregl-popup-content {
        font-family: var(--font-body);
        padding: 0.5rem 0.65rem;
        border-radius: 10px;
        font-size: 0.82rem;
      }

      :host ::ng-deep .maplibregl-ctrl-attrib {
        font-size: 9px;
      }

      @keyframes rise {
        from {
          opacity: 0;
          transform: translateY(10px);
        }
        to {
          opacity: 1;
          transform: translateY(0);
        }
      }

      @media (min-width: 640px) {
        .home {
          width: min(100%, 32rem);
        }
        .map-frame {
          height: min(40dvh, 18rem);
        }
      }
    `,
  ],
})
export class HomeComponent implements OnInit, AfterViewInit, OnDestroy {
  @ViewChild('mapContainer', { static: true }) private mapContainer!: ElementRef<HTMLDivElement>;

  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly host = inject(ElementRef<HTMLElement>);
  private readonly cdr = inject(ChangeDetectorRef);

  private map?: MapLibreMap;
  private markers: Marker[] = [];
  private readonly markerEls = new globalThis.Map<number, HTMLElement>();
  private pendingWalks: WalkPin[] | null = null;
  private mapReady = false;
  private walksRequestStarted = false;
  private resizeObserver?: ResizeObserver;
  private pulseTimer?: ReturnType<typeof setTimeout>;

  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  protected readonly pinCount = signal(0);
  protected readonly walks = signal<WalkPin[]>([]);
  protected readonly myBookings = signal<HomeBooking[]>([]);
  protected readonly query = signal('');
  protected readonly typeFilter = signal<WalkFilter>('ALL');
  protected readonly rateableWalk = signal<RateableWalk | null>(null);
  protected readonly firstName = signal('là');
  protected readonly membershipLabel = signal('Invité · découverte');
  protected readonly membershipRole = signal('USER');
  protected readonly cityHint = signal<string | null>(null);
  protected readonly pulsedWalkId = signal<number | null>(null);
  protected readonly loggedIn = this.auth.loggedIn;

  /** Réservations actives à venir (confirmées ou paiement en attente). */
  protected readonly myUpcomingBookings = computed(() => {
    const now = Date.now();
    return this.myBookings()
      .filter((b) => {
        if (b.status !== 'CONFIRMED' && b.status !== 'PENDING_PAYMENT') {
          return false;
        }
        if (!b.startsAt) {
          return true;
        }
        return new Date(b.startsAt).getTime() >= now - 2 * 60 * 60 * 1000;
      })
      .sort((a, b) => {
        const ta = a.startsAt ? new Date(a.startsAt).getTime() : Number.MAX_SAFE_INTEGER;
        const tb = b.startsAt ? new Date(b.startsAt).getTime() : Number.MAX_SAFE_INTEGER;
        return ta - tb;
      });
  });

  protected readonly greetingTitle = computed(() =>
    this.loggedIn() ? `Salut ${this.firstName()}` : 'Bienvenue',
  );

  protected readonly greetingLead = computed(() =>
    this.loggedIn() ? 'Prêts pour une balade ?' : 'Trouve une balade près de chez toi.',
  );

  protected readonly canOrganize = computed(() => {
    const roles = this.auth.roles();
    return (
      roles.includes('COMMUNITY_ORG') ||
      roles.includes('ADMIN') ||
      roles.includes('WALKER_STAFF') ||
      roles.includes('WALKER_INDEP')
    );
  });

  protected readonly filteredWalks = computed(() => {
    const q = this.query().trim().toLowerCase();
    const type = this.typeFilter();
    let list = [...this.walks()].sort(
      (a, b) => new Date(a.startsAt).getTime() - new Date(b.startsAt).getTime(),
    );
    if (type === 'INDEP') {
      list = list.filter((w) => (w.walkType || '').toUpperCase() === 'INDEP_GUIDED');
    } else if (type === 'GUIDED') {
      list = list.filter((w) => (w.walkType || '').toUpperCase() !== 'COMMUNITY');
    }
    if (!q) {
      return list;
    }
    return list.filter((w) =>
      [w.title, w.cityName, w.meetingPointName, w.meetingPointAddress, w.description]
        .filter(Boolean)
        .some((v) => String(v).toLowerCase().includes(q)),
    );
  });

  protected readonly nextWalk = computed(() => {
    const list = [...this.walks()].sort(
      (a, b) => new Date(a.startsAt).getTime() - new Date(b.startsAt).getTime(),
    );
    return list[0] ?? null;
  });

  protected readonly weekWalks = computed(() => {
    const next = this.nextWalk();
    const all = this.filteredWalks().filter((w) => w.id !== next?.id);
    let list = all.slice(0, 6);
    const pulseId = this.pulsedWalkId();
    if (pulseId != null && next?.id !== pulseId && !list.some((w) => w.id === pulseId)) {
      const found = all.find((w) => w.id === pulseId);
      if (found) {
        list = [found, ...list].slice(0, 6);
      }
    }
    return list;
  });

  protected readonly weekCity = computed(() => {
    const cities = this.filteredWalks()
      .map((w) => w.cityName)
      .filter((c): c is string => !!c);
    if (cities.length === 0) {
      return null;
    }
    const top = cities[0];
    return cities.every((c) => c === top) ? top : null;
  });

  /** Zoom ville si la recherche cible clairement une ville (tous les résultats même ville). */
  protected readonly searchFocusCity = computed(() => {
    const q = this.query().trim().toLowerCase();
    if (!q) {
      return null;
    }
    const city = this.weekCity();
    if (!city) {
      return null;
    }
    const matchesCity = this.filteredWalks().some((w) => (w.cityName ?? '').toLowerCase().includes(q));
    return matchesCity ? city : null;
  });

  protected readonly mapFocusLabel = computed(() => {
    const city = this.searchFocusCity();
    if (city) {
      return `Balades à ${city}`;
    }
    const q = this.query().trim();
    if (q) {
      return `Résultats pour « ${q} »`;
    }
    return null;
  });

  ngOnInit(): void {
    if (this.auth.loggedIn()) {
      this.applyRoleBadge(this.auth.roles());
      this.http.get<UserProfileLite>('/api/me/profile').subscribe({
        next: (p) => {
          this.firstName.set(p.firstName || 'là');
          this.applyRoleBadge(p.roles ?? this.auth.roles());
        },
        error: () => {
          this.firstName.set('là');
        },
      });
      this.loadMyBookings();
      this.loadRateable();
    }
  }

  protected nextWalkWhen(walk: WalkPin): string {
    const start = new Date(walk.startsAt);
    const time = start.toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
    const place = walk.meetingPointName || walk.meetingPointAddress || walk.cityName || 'Lieu à préciser';
    return `${this.daysUntilLabel(walk.startsAt)} · ${time} · ${place}`;
  }

  protected reviewTitle(walk: RateableWalk): string {
    const when = walk.startsAt
      ? new Date(walk.startsAt).toLocaleDateString('fr-FR', { weekday: 'short', day: 'numeric', month: 'short' })
      : 'la dernière balade';
    const title = walk.walkTitle || 'la balade';
    return `Alors, ${when} · ${title} ?`;
  }

  protected bookingStatusShort(status: string): string {
    return bookingStatusLabel(status);
  }

  ngAfterViewInit(): void {
    // Même chunk que Map : setWorkerUrl dans main.ts peut viser une autre instance du module.
    setWorkerUrl(new URL('maplibre-gl-worker.mjs', document.baseURI).href);

    const map = new MapLibreMap({
      container: this.mapContainer.nativeElement,
      style: basemapStyle(),
      center: [2.5, 46.6],
      zoom: 5.1,
      minZoom: 4.2,
      maxZoom: 14,
      maxBounds: [
        [-6.5, 40.8],
        [10.5, 51.8],
      ],
    });
    this.map = map;
    map.addControl(new NavigationControl({ showCompass: false }), 'top-right');
    map.once('load', () => {
      this.mapReady = true;
      map.resize();
      this.renderPendingMarkers();
    });
    this.loadWalks();
    this.resizeObserver = new ResizeObserver(() => this.map?.resize());
    this.resizeObserver.observe(this.mapContainer.nativeElement);
  }

  ngOnDestroy(): void {
    if (this.pulseTimer) {
      clearTimeout(this.pulseTimer);
    }
    this.resizeObserver?.disconnect();
    this.clearMarkers();
    this.map?.remove();
  }

  protected onQuery(event: Event): void {
    const value = (event.target as HTMLInputElement).value;
    this.query.set(value);
    this.refreshMapForSelection();
  }

  protected clearQuery(): void {
    this.query.set('');
    this.refreshMapForSelection({ forceFrance: true });
  }

  protected daysUntilLabel(startsAt: string): string {
    const start = new Date(startsAt);
    const now = new Date();
    const dayMs = 24 * 60 * 60 * 1000;
    const diff = Math.ceil((start.setHours(0, 0, 0, 0) - now.setHours(0, 0, 0, 0)) / dayMs);
    if (diff <= 0) {
      return "Aujourd'hui";
    }
    if (diff === 1) {
      return 'J-1';
    }
    return `J-${diff}`;
  }

  protected formatDuration(minutes: number): string {
    const h = Math.floor(minutes / 60);
    const m = minutes % 60;
    if (h === 0) {
      return `${m} min`;
    }
    if (m === 0) {
      return `${h} h`;
    }
    return `${h} h ${String(m).padStart(2, '0')}`;
  }

  protected remaining(walk: WalkPin): number {
    return Math.max(0, walk.capacity - walk.bookedCount);
  }

  protected seatsLeft(walk: WalkPin): string {
    const left = this.remaining(walk);
    if (left <= 0) {
      return 'Complet';
    }
    if (left <= 3) {
      return `${left} place${left > 1 ? 's' : ''} restante${left > 1 ? 's' : ''}`;
    }
    return `${walk.bookedCount} / ${walk.capacity} chiens`;
  }

  protected typeLabel(walkType: string): string {
    return walkTypeLabel(walkType);
  }

  protected typePillClass(walkType: string): string {
    const t = (walkType || '').toUpperCase();
    if (t.includes('COMMUN') || t.includes('OPEN')) {
      return 'bw-pill bw-pill-community';
    }
    return 'bw-pill bw-pill-guided';
  }

  protected energyHint(minutes: number): string {
    if (minutes >= 90) {
      return 'Énergie +++';
    }
    if (minutes >= 60) {
      return 'Énergie ++';
    }
    return 'Énergie +';
  }

  protected priceLabel(walk: WalkPin): string {
    if (walk.priceCents <= 0) {
      return 'Gratuite · adhérents';
    }
    return 'Incluse dans l’adhésion';
  }

  private loadWalks(): void {
    if (this.walksRequestStarted) {
      return;
    }
    this.walksRequestStarted = true;
    this.http.get<WalkPin[]>('/api/walks').subscribe({
      next: (walks) => {
        this.walks.set(walks);
        this.loading.set(false);
        const cities = [...new Set(walks.map((w) => w.cityName).filter(Boolean))];
        if (cities.length > 1) {
          this.cityHint.set(`${cities.length} villes`);
        } else if (cities[0]) {
          this.cityHint.set(String(cities[0]));
        }
        this.refreshMapForSelection();
      },
      error: () => {
        this.loading.set(false);
        this.error.set('Impossible de charger les balades.');
      },
    });
  }

  private loadMyBookings(): void {
    this.http.get<HomeBooking[]>('/api/bookings').subscribe({
      next: (rows) => this.myBookings.set(rows),
      error: () => this.myBookings.set([]),
    });
  }

  private loadRateable(): void {
    this.http.get<RateableWalk[]>('/api/walk-ratings/rateable').subscribe({
      next: (rows) => this.rateableWalk.set(rows.find((row) => row.canRate) ?? rows[0] ?? null),
      error: () => this.rateableWalk.set(null),
    });
  }

  private refreshMapForSelection(options: { forceFrance?: boolean } = {}): void {
    const source = this.filteredWalks();
    const withCoords = source.filter(
      (w) => w.lat != null && w.lng != null && Number.isFinite(w.lat) && Number.isFinite(w.lng),
    );
    this.pendingWalks = withCoords;
    this.pinCount.set(withCoords.length);
    this.renderPendingMarkers(options);
  }

  private renderPendingMarkers(options: { forceFrance?: boolean } = {}): void {
    if (!this.mapReady || this.pendingWalks === null) {
      return;
    }
    const focused = !!this.query().trim() && this.pendingWalks.length > 0;
    this.placeMarkers(this.pendingWalks, {
      cityFocus: focused,
      forceFrance: options.forceFrance,
    });
  }

  private placeMarkers(
    walks: WalkPin[],
    options: { cityFocus?: boolean; forceFrance?: boolean } = {},
  ): void {
    const map = this.map;
    if (!map) {
      return;
    }
    this.clearMarkers();

    for (const walk of walks) {
      const el = document.createElement('button');
      el.type = 'button';
      el.className = 'bw-marker';
      el.setAttribute('aria-label', `${walk.title} — ${walk.cityName ?? ''}`);
      el.addEventListener('click', (event) => {
        event.stopPropagation();
        this.highlightMarker(walk.id);
        this.map?.flyTo({
          center: [walk.lng!, walk.lat!],
          zoom: Math.max(this.map.getZoom(), 12),
          duration: 700,
        });
        this.pulseWalkTile(walk.id);
      });

      const popup = new Popup({ offset: 18, closeButton: false }).setHTML(
        `<strong>${escapeHtml(walk.title)}</strong><br/><span>${escapeHtml(walk.cityName ?? '')}</span>`,
      );

      const marker = new Marker({ element: el, anchor: 'bottom' })
        .setLngLat([walk.lng!, walk.lat!])
        .setPopup(popup)
        .addTo(map);

      this.markers.push(marker);
      this.markerEls.set(walk.id, el);
    }

    if (options.forceFrance) {
      map.flyTo({ center: [2.5, 46.6], zoom: 5.1, duration: 700 });
      return;
    }

    const cityFocus = !!options.cityFocus;
    if (walks.length >= 2) {
      const bounds = new LngLatBounds();
      for (const walk of walks) {
        bounds.extend([walk.lng!, walk.lat!]);
      }
      map.fitBounds(bounds, {
        padding: cityFocus ? 48 : 36,
        maxZoom: cityFocus ? 13 : 5.8,
        duration: 900,
      });
      return;
    }
    if (walks.length === 1) {
      map.flyTo({
        center: [walks[0].lng!, walks[0].lat!],
        zoom: cityFocus ? 13 : 10,
        duration: 900,
      });
      return;
    }

    map.flyTo({ center: [2.5, 46.6], zoom: 5.1, duration: 700 });
  }

  private applyRoleBadge(roles: string[] | null | undefined): void {
    const badge = homeRoleBadge(roles);
    this.membershipRole.set(badge.role);
    this.membershipLabel.set(badge.label);
  }

  private highlightMarker(walkId: number): void {
    for (const [id, el] of this.markerEls) {
      el.classList.toggle('is-active', id === walkId);
    }
  }

  private pulseWalkTile(walkId: number): void {
    this.pulsedWalkId.set(walkId);
    this.cdr.detectChanges();
    if (this.pulseTimer) {
      clearTimeout(this.pulseTimer);
    }
    requestAnimationFrame(() => {
      const tile = this.host.nativeElement.querySelector(
        `[data-walk-id="${walkId}"]`,
      ) as HTMLElement | null;
      tile?.scrollIntoView({ behavior: 'smooth', block: 'center' });
    });
    this.pulseTimer = setTimeout(() => this.pulsedWalkId.set(null), 5200);
  }

  private clearMarkers(): void {
    for (const marker of this.markers) {
      marker.remove();
    }
    this.markers = [];
    this.markerEls.clear();
  }
}

function escapeHtml(value: string): string {
  return value
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;');
}
