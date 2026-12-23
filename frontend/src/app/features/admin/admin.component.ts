// Tableau de bord administration.
import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal, ChangeDetectionStrategy } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { FormBuilder, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AdminApprovalReminderService } from '../../core/admin-approval-reminder.service';
import { dogAvatarSrc } from '../../shared/dog-avatar';
import {
  dangerCategoryLabel,
  docTypeLabel,
  documentStatusLabel,
  energyLabel,
  roleLabel,
  sexLabel,
  sizeLabel,
  sociabilityLabel,
  sterilizedLabel,
  traitLevelLabel,
  walkStatusLabel,
} from '../../shared/labels';

interface DashboardStats {
  users: number;
  walks: number;
  bookings: number;
  memberships: number;
  revenueCents: number;
  commissionCents: number;
}

interface PendingDogPhoto {
  id: number;
  url: string;
  sortOrder: number;
}

interface PendingDogDocument {
  id: number;
  docType: string;
  signedUrl?: string | null;
  expiresAt?: string | null;
  status: string;
}

interface PendingDog {
  id: number;
  name: string;
  breed: string;
  birthDate?: string | null;
  sex?: string;
  sterilized?: boolean;
  weightKg?: number | null;
  sizeCategory?: string;
  identificationNumber?: string | null;
  energyLevel?: string;
  sociabilityDogs?: string;
  sociabilityHumans?: string;
  recallLevel?: string | null;
  leashPulling?: string | null;
  attentionNotes?: string | null;
  dangerCategory?: string | null;
  dossierStatus: string;
  createdAt: string;
  photos?: PendingDogPhoto[];
  avatarKey?: string | null;
  ownerUserId?: number;
  ownerFirstName?: string;
  ownerLastName?: string;
  ownerRoles?: string[];
  documents?: PendingDogDocument[];
}

interface DogReviewConversation {
  id: number;
}

interface PendingProfile {
  userId: number;
  email: string;
  firstName: string;
  lastName: string;
  phone?: string | null;
  cityId?: number | null;
  reviewStatus: string;
}

interface OpenReport {
  id: number;
  reporterId: number;
  targetType: string;
  targetId: number;
  reason: string;
  status: string;
}

interface ArchivedWalk {
  id: number;
  title: string;
  status: string;
  startsAt: string;
  archivedAt?: string | null;
  bookedCount: number;
}

interface AccountInvitation {
  id: number;
  email: string;
  firstName?: string | null;
  lastName?: string | null;
  expiresAt: string;
  createdAt: string;
  status: string;
}

interface InvitationSendResponse {
  email: string;
  status: string;
}

interface AdminUserAccount {
  id: number;
  email: string;
  firstName: string;
  lastName: string;
  pseudo?: string | null;
  roles: string[];
}

const ASSIGNABLE_ROLES = ['USER', 'MEMBER', 'COMMUNITY_ORG', 'WALKER_STAFF', 'WALKER_INDEP', 'ADMIN'] as const;

@Component({
  selector: 'app-admin',
  standalone: true,
  imports: [RouterLink, DatePipe, ReactiveFormsModule, FormsModule],
  template: `
    <div class="admin-page">
      <header class="page-header">
        <div class="header-row">
          <div>
            <h1>Administration</h1>
            <p class="subtitle">Tableau de bord, invitations, rôles, validation chiens et profils.</p>
          </div>
          <div class="header-actions">
            <a routerLink="/messaging" class="btn-ghost">Modérer messages</a>
            <a routerLink="/admin/settings" class="btn-ghost">Paramètres</a>
          </div>
        </div>
      </header>

      @if (error()) {
        <p class="banner error" role="alert">{{ error() }}</p>
      }
      @if (inviteMessage()) {
        <p class="banner success" role="status">{{ inviteMessage() }}</p>
      }
      @if (roleMessage()) {
        <p class="banner success" role="status">{{ roleMessage() }}</p>
      }

      @if (stats()) {
        <div class="stats-grid">
          <div class="stat-card">
            <span class="stat-value">{{ stats()?.users }}</span>
            <span class="stat-label">Utilisateurs</span>
          </div>
          <div class="stat-card">
            <span class="stat-value">{{ stats()?.bookings }}</span>
            <span class="stat-label">Réservations</span>
          </div>
          <div class="stat-card accent">
            <span class="stat-value">{{ pendingDogs().length }}</span>
            <span class="stat-label">Chiens en attente</span>
          </div>
          <div class="stat-card accent">
            <span class="stat-value">{{ pendingProfiles().length }}</span>
            <span class="stat-label">Profils en attente</span>
          </div>
        </div>
      }

      <section class="panel" aria-labelledby="invite-title">
        <div class="panel-head">
          <h2 id="invite-title">Inviter un membre</h2>
        </div>
        <p class="muted hint">
          L’invitation part par e-mail. Un nouveau membre crée son compte depuis le lien, puis se
          connecte. Un compte déjà existant reçoit un lien de connexion.
        </p>
        <form class="invite-form" [formGroup]="inviteForm" (ngSubmit)="sendInvitation()">
          <label>
            E-mail
            <input formControlName="email" type="email" autocomplete="off" />
          </label>
          <label>
            Prénom (optionnel)
            <input formControlName="firstName" type="text" autocomplete="off" />
          </label>
          <label>
            Nom (optionnel)
            <input formControlName="lastName" type="text" autocomplete="off" />
          </label>
          <button class="btn-approve" type="submit" [disabled]="sendingInvite() || inviteForm.invalid">
            {{ sendingInvite() ? 'Envoi…' : 'Envoyer l’invitation' }}
          </button>
        </form>
        <div class="panel-head invite-list-head">
          <h3>Invitations en attente</h3>
          <button class="btn-ghost" type="button" (click)="loadInvitations()" [disabled]="loadingInvites()">
            Actualiser
          </button>
        </div>
        @if (loadingInvites()) {
          <p class="muted">Chargement…</p>
        } @else if (invitations().length === 0) {
          <p class="muted">Aucune invitation en attente.</p>
        } @else {
          <ul class="pending-list">
            @for (invite of invitations(); track invite.id) {
              <li class="pending-item">
                <div class="dog-info">
                  <strong>{{ inviteName(invite) }}</strong>
                  <span>{{ invite.email }}</span>
                  <span class="dog-detail">Expire le {{ invite.expiresAt | date: 'd MMM yyyy' }}</span>
                </div>
                <div class="actions">
                  <button class="btn-approve" type="button" (click)="resendInvitation(invite.id)">
                    Renvoyer
                  </button>
                  <button class="btn-reject" type="button" (click)="revokeInvitation(invite.id)">
                    Annuler
                  </button>
                </div>
              </li>
            }
          </ul>
        }
      </section>

      <section class="panel" aria-labelledby="roles-title">
        <div class="panel-head">
          <h2 id="roles-title">Rôles des comptes</h2>
        </div>
        <p class="muted hint">
          Cherchez un compte par e-mail, prénom, nom ou pseudo, puis attribuez un ou plusieurs rôles.
        </p>
        <form class="invite-form search-form" [formGroup]="userSearchForm" (ngSubmit)="searchUsers()">
          <label>
            Rechercher un compte
            <input
              formControlName="query"
              type="search"
              autocomplete="off"
              placeholder="E-mail, nom ou pseudo"
            />
          </label>
          <button class="btn-approve" type="submit" [disabled]="searchingUsers() || userSearchForm.invalid">
            {{ searchingUsers() ? 'Recherche…' : 'Rechercher' }}
          </button>
        </form>
        @if (userSearchDone() && userResults().length === 0) {
          <p class="muted">Aucun compte trouvé.</p>
        } @else if (userResults().length > 0) {
          <ul class="pending-list">
            @for (account of userResults(); track account.id) {
              <li class="pending-item" [class.selected]="selectedUser()?.id === account.id">
                <div class="dog-info">
                  <strong>{{ accountName(account) }}</strong>
                  <span>{{ account.email }}</span>
                  <span class="dog-detail">{{ accountRoles(account) }}</span>
                </div>
                <div class="actions">
                  <button class="btn-ghost" type="button" (click)="selectUser(account)">Modifier les rôles</button>
                </div>
              </li>
            }
          </ul>
        }
        @if (selectedUser(); as account) {
          <div class="role-editor">
            <h3>{{ accountName(account) }}</h3>
            <p class="muted">{{ account.email }}</p>
            <div class="role-grid">
              @for (role of assignableRoles; track role) {
                <label class="role-option">
                  <input
                    type="checkbox"
                    [checked]="draftRoles().includes(role)"
                    [disabled]="role === 'USER' || savingRoles()"
                    (change)="toggleRole(role, $event)"
                  />
                  {{ roleLabel(role) }}
                </label>
              }
            </div>
            <button class="btn-approve" type="button" (click)="saveRoles()" [disabled]="savingRoles()">
              {{ savingRoles() ? 'Enregistrement…' : 'Enregistrer les rôles' }}
            </button>
          </div>
        }
      </section>

      <section class="panel" aria-labelledby="pending-profiles-title">
        <div class="panel-head">
          <h2 id="pending-profiles-title">Profils en attente de validation</h2>
          <button class="btn-ghost" (click)="loadPendingProfiles()" [disabled]="loadingProfiles()">
            Actualiser
          </button>
        </div>

        @if (loadingProfiles()) {
          <p class="muted">Chargement…</p>
        } @else if (pendingProfiles().length === 0) {
          <p class="muted">Aucun profil en attente.</p>
        } @else {
          <ul class="pending-list">
            @for (profile of pendingProfiles(); track profile.userId) {
              <li class="pending-item">
                <div class="dog-info">
                  <strong>{{ profile.firstName }} {{ profile.lastName }}</strong>
                  <span>{{ profile.email }}</span>
                  <span class="dog-detail"
                    >Tél. {{ profile.phone || '—' }}
                    @if (profile.cityId) {
                      · Ville #{{ profile.cityId }}
                    }
                  </span>
                </div>
                <div class="actions">
                  <button class="btn-approve" (click)="approveProfile(profile.userId)">Approuver</button>
                  <button class="btn-reject" (click)="rejectProfile(profile.userId)">Rejeter</button>
                </div>
              </li>
            }
          </ul>
        }
      </section>

      <section class="panel" aria-labelledby="pending-title">
        <div class="panel-head">
          <h2 id="pending-title">Chiens en attente de validation</h2>
          <button class="btn-ghost" (click)="loadPending()" [disabled]="loadingPending()">
            Actualiser
          </button>
        </div>

        @if (loadingPending()) {
          <p class="muted">Chargement…</p>
        } @else if (pendingDogs().length === 0) {
          <p class="muted">Aucun chien en attente de validation.</p>
        } @else {
          <ul class="pending-list">
            @for (dog of pendingDogs(); track dog.id) {
              <li class="pending-item dog-review-item">
                <div class="dog-review">
                  <div class="dog-review-head">
                    <img class="dog-avatar" [src]="avatarSrc(dog.avatarKey)" [alt]="'Avatar de ' + dog.name" />
                    <div>
                      <strong>{{ dog.name }}</strong>
                      <span class="dog-detail">Race : {{ dog.breed }}</span>
                    </div>
                  </div>
                  <dl class="dog-facts">
                    <div><dt>Sexe</dt><dd>{{ sexLabel(dog.sex) }}</dd></div>
                    <div><dt>Stérilisé</dt><dd>{{ sterilizedLabel(dog.sterilized) }}</dd></div>
                    <div>
                      <dt>Date de naissance</dt>
                      <dd>{{ dog.birthDate ? (dog.birthDate | date: 'd MMMM yyyy') : '—' }}</dd>
                    </div>
                    <div>
                      <dt>Poids</dt>
                      <dd>{{ dog.weightKg != null ? dog.weightKg + ' kg' : '—' }}</dd>
                    </div>
                    <div><dt>Taille</dt><dd>{{ sizeLabel(dog.sizeCategory) }}</dd></div>
                    <div><dt>Énergie</dt><dd>{{ energyLabel(dog.energyLevel) }}</dd></div>
                    <div><dt>Sociabilité chiens</dt><dd>{{ sociabilityLabel(dog.sociabilityDogs) }}</dd></div>
                    <div><dt>Sociabilité humains</dt><dd>{{ sociabilityLabel(dog.sociabilityHumans) }}</dd></div>
                    <div><dt>Rappel</dt><dd>{{ traitLevelLabel(dog.recallLevel) }}</dd></div>
                    <div><dt>Traction de laisse</dt><dd>{{ traitLevelLabel(dog.leashPulling) }}</dd></div>
                    <div><dt>Catégorie danger</dt><dd>{{ dangerCategoryLabel(dog.dangerCategory) }}</dd></div>
                    <div>
                      <dt>N° d’identification</dt>
                      <dd>{{ dog.identificationNumber || '—' }}</dd>
                    </div>
                    <div class="dog-facts-wide">
                      <dt>Notes d’attention</dt>
                      <dd>{{ dog.attentionNotes || '—' }}</dd>
                    </div>
                  </dl>
                  @if (dog.photos && dog.photos.length > 0) {
                    <div class="dog-photos" aria-label="Photos du chien">
                      @for (photo of dog.photos; track photo.id) {
                        <img [src]="photo.url" [alt]="'Photo de ' + dog.name" />
                      }
                    </div>
                  }
                  <div class="dog-docs">
                    <h3>Documents du dossier</h3>
                    @if (!dog.documents || dog.documents.length === 0) {
                      <p class="muted">
                        Aucun document renseigné. L’approbation reste possible, avec une réserve de huit
                        jours pour fournir la vaccination et l’assurance RC.
                      </p>
                    } @else {
                      <ul>
                        @for (doc of dog.documents; track doc.id) {
                          <li>
                            {{ docTypeLabel(doc.docType) }} · {{ documentStatusLabel(doc.status) }}
                            @if (doc.expiresAt) {
                              · expire le {{ doc.expiresAt | date: 'd MMMM yyyy' }}
                            }
                            @if (doc.signedUrl) {
                              · <a [href]="doc.signedUrl" target="_blank" rel="noopener">Télécharger</a>
                            }
                          </li>
                        }
                      </ul>
                    }
                  </div>
                  <div class="owner-block">
                    <h3>Maître du chien</h3>
                    <p>Prénom : {{ dog.ownerFirstName || '—' }}</p>
                    <p>Nom : {{ dog.ownerLastName || '—' }}</p>
                    <p>Rôle : {{ ownerRolesLabel(dog.ownerRoles) }}</p>
                    @if (messageDogId() === dog.id) {
                      <label class="owner-message">
                        Message au maître
                        <textarea
                          rows="3"
                          maxlength="2000"
                          [ngModel]="ownerMessageDraft()"
                          (ngModelChange)="ownerMessageDraft.set($event)"
                          placeholder="Écrire un message au maître…"
                        ></textarea>
                      </label>
                      <div class="actions">
                        <button
                          type="button"
                          class="btn-approve"
                          (click)="sendOwnerMessage(dog)"
                          [disabled]="sendingOwnerMessage()"
                        >
                          {{ sendingOwnerMessage() ? 'Envoi…' : 'Envoyer le message' }}
                        </button>
                        <button type="button" class="btn-ghost" (click)="cancelOwnerMessage()">Annuler</button>
                      </div>
                    } @else {
                      <button type="button" class="btn-ghost" (click)="startOwnerMessage(dog.id)">
                        Envoyer un message au maître
                      </button>
                    }
                    @if (ownerConversationId() && messageSentDogId() === dog.id) {
                      <p class="muted">
                        Conversation ouverte avec le maître.
                        <a [routerLink]="['/messaging']" [queryParams]="{ conversation: ownerConversationId() }"
                          >Ouvrir la conversation</a
                        >
                      </p>
                    }
                  </div>
                </div>
                <div class="actions">
                  <button class="btn-approve" (click)="approve(dog.id)">Approuver</button>
                  <button class="btn-reject" (click)="reject(dog.id)">Rejeter</button>
                </div>
              </li>
            }
          </ul>
        }
      </section>

      <section class="panel archived-panel" aria-labelledby="archived-title">
        <div class="panel-head">
          <h2 id="archived-title">Balades archivées</h2>
          <button class="btn-ghost" (click)="loadArchived()" [disabled]="loadingArchived()">
            Actualiser
          </button>
        </div>
        <p class="muted hint">
          Les balades sont archivées (pas supprimées). Seul un admin peut les supprimer
          définitivement, et seulement sans réservation liée.
        </p>
        @if (loadingArchived()) {
          <p class="muted">Chargement…</p>
        } @else if (archivedWalks().length === 0) {
          <p class="muted">Aucune balade archivée.</p>
        } @else {
          <ul class="pending-list">
            @for (walk of archivedWalks(); track walk.id) {
              <li class="pending-item">
                <div class="dog-info">
                  <strong>{{ walk.title }}</strong>
                  <span
                    >{{ walkStatusLabel(walk.status) }} · {{ walk.startsAt | date: 'EEEE d MMM · HH:mm' }}
                    @if (walk.archivedAt) {
                      · archivée {{ walk.archivedAt | date: 'd MMM yyyy' }}
                    }
                  </span>
                  <span class="dog-detail">{{ walk.bookedCount }} réservation(s)</span>
                </div>
                <div class="actions">
                  <button
                    class="btn-reject"
                    [disabled]="actingWalkId() === walk.id || walk.bookedCount > 0"
                    (click)="deleteWalk(walk)"
                    [title]="
                      walk.bookedCount > 0
                        ? 'Suppression impossible : réservations liées'
                        : 'Suppression définitive'
                    "
                  >
                    Supprimer
                  </button>
                </div>
              </li>
            }
          </ul>
        }
      </section>

      <section class="panel archived-panel">
        <div class="panel-head">
          <h2>Signalements ouverts</h2>
        </div>
        @if (openReports().length === 0) {
          <p class="hint">Aucun signalement en attente.</p>
        } @else {
          <ul class="report-list">
            @for (report of openReports(); track report.id) {
              <li>
                <div>
                  <strong>{{ report.targetType }} #{{ report.targetId }}</strong>
                  <p>{{ report.reason }}</p>
                </div>
                <div class="actions">
                  @if (report.targetType === 'WALK_PHOTO') {
                    <button type="button" class="btn-reject" (click)="decideReport(report.id, 'HIDE')">
                      Masquer
                    </button>
                    <button type="button" class="btn-reject" (click)="decideReport(report.id, 'DELETE')">
                      Supprimer
                    </button>
                  }
                  <button type="button" (click)="decideReport(report.id, 'REJECTED')">Rejeter</button>
                </div>
              </li>
            }
          </ul>
        }
      </section>
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.Eager,
  styles: [
    `
      .admin-page {
        max-width: 900px;
        margin: 0 auto;
        padding: 1.5rem 1rem;
      }
      .page-header {
        margin-bottom: 1.5rem;
      }
      .header-row {
        display: flex;
        justify-content: space-between;
        align-items: flex-start;
        gap: 1rem;
        flex-wrap: wrap;
      }
      .header-actions {
        display: flex;
        flex-wrap: wrap;
        gap: 0.5rem;
      }
      h1 {
        font-family: var(--font-display);
        margin: 0 0 0.25rem;
      }
      .subtitle {
        color: var(--muted);
        margin: 0;
      }
      .stats-grid {
        display: grid;
        grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
        gap: 1rem;
        margin-bottom: 1.5rem;
      }
      .stat-card {
        background: white;
        border-radius: 12px;
        padding: 1.25rem;
        text-align: center;
        box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
      }
      .stat-card.accent {
        background: var(--accent);
        color: white;
      }
      .stat-value {
        display: block;
        font-size: 2rem;
        font-weight: 700;
        font-family: var(--font-display);
      }
      .stat-label {
        font-size: 0.85rem;
        opacity: 0.8;
      }
      .panel {
        background: white;
        border-radius: 12px;
        padding: 1.5rem;
        box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
        margin-bottom: 1.25rem;
      }
      .archived-panel {
        margin-top: 1.25rem;
      }
      .invite-form {
        display: grid;
        grid-template-columns: repeat(auto-fit, minmax(160px, 1fr));
        gap: 0.75rem;
        align-items: end;
        margin-bottom: 1.25rem;
      }
      .invite-form label {
        display: flex;
        flex-direction: column;
        gap: 4px;
        font-size: 0.85rem;
        font-weight: 600;
      }
      .invite-form input {
        padding: 0.55rem 0.7rem;
        border: 1px solid var(--line);
        border-radius: 8px;
        font-size: 0.95rem;
      }
      .search-form {
        grid-template-columns: minmax(220px, 1fr) auto;
      }
      .pending-item.selected {
        outline: 2px solid var(--accent);
      }
      .role-editor {
        margin-top: 1.25rem;
        padding-top: 1rem;
        border-top: 1px solid var(--line);
      }
      .role-editor h3 {
        margin: 0 0 0.2rem;
        font-size: 1rem;
      }
      .role-grid {
        display: grid;
        grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
        gap: 0.5rem 1rem;
        margin: 0.85rem 0 1rem;
      }
      .role-option {
        display: flex;
        align-items: center;
        gap: 0.45rem;
        font-size: 0.9rem;
      }
      .invite-list-head {
        margin-top: 0.5rem;
      }
      .invite-list-head h3 {
        margin: 0;
        font-size: 1rem;
      }
      .banner.success {
        background: #e6f4ea;
        color: #1e6b3a;
        padding: 0.75rem 1rem;
        border-radius: 8px;
        margin-bottom: 1rem;
        font-size: 0.9rem;
      }
      .report-list {
        list-style: none;
        margin: 0;
        padding: 0;
        display: flex;
        flex-direction: column;
        gap: 0.75rem;
      }
      .report-list li {
        display: flex;
        justify-content: space-between;
        gap: 0.75rem;
        flex-wrap: wrap;
      }
      .report-list p {
        margin: 0.2rem 0 0;
        font-size: 0.85rem;
        color: var(--muted);
      }
      .hint {
        margin: 0 0 0.85rem;
        font-size: 0.85rem;
      }
      .panel h2 {
        font-family: var(--font-display);
        font-size: 1.1rem;
        margin: 0;
      }
      .panel-head {
        display: flex;
        justify-content: space-between;
        align-items: center;
        margin-bottom: 1rem;
      }
      .btn-ghost {
        background: transparent;
        border: 1px solid var(--line);
        border-radius: 8px;
        padding: 0.4rem 0.9rem;
        font-size: 0.88rem;
        cursor: pointer;
        color: var(--muted);
      }
      .btn-ghost:hover {
        border-color: var(--accent);
        color: var(--accent);
      }
      .pending-list {
        list-style: none;
        padding: 0;
        margin: 0;
        display: flex;
        flex-direction: column;
        gap: 0.75rem;
      }
      .pending-item {
        display: flex;
        justify-content: space-between;
        align-items: center;
        padding: 0.75rem 1rem;
        background: var(--bg);
        border-radius: 8px;
        gap: 1rem;
        flex-wrap: wrap;
      }
      .dog-info {
        display: flex;
        flex-direction: column;
        gap: 2px;
      }
      .dog-info span {
        font-size: 0.85rem;
        color: var(--muted);
      }
      .dog-detail {
        font-size: 0.8rem !important;
        line-height: 1.35;
      }
      .actions {
        display: flex;
        gap: 0.5rem;
        flex-wrap: wrap;
      }
      .dog-review-item {
        align-items: flex-start;
        flex-direction: column;
      }
      .dog-review {
        width: 100%;
        display: flex;
        flex-direction: column;
        gap: 0.75rem;
      }
      .dog-review-head {
        display: flex;
        align-items: center;
        gap: 0.75rem;
      }
      .dog-review-head strong {
        display: block;
      }
      .dog-avatar {
        width: 56px;
        height: 56px;
        border-radius: 12px;
        object-fit: cover;
        background: white;
      }
      .dog-facts {
        display: grid;
        grid-template-columns: repeat(auto-fit, minmax(160px, 1fr));
        gap: 0.45rem 1rem;
        margin: 0;
      }
      .dog-facts div {
        display: flex;
        flex-direction: column;
        gap: 0.1rem;
      }
      .dog-facts dt {
        font-size: 0.75rem;
        color: var(--muted);
        font-weight: 600;
      }
      .dog-facts dd {
        margin: 0;
        font-size: 0.9rem;
      }
      .dog-facts-wide {
        grid-column: 1 / -1;
      }
      .dog-photos {
        display: flex;
        flex-wrap: wrap;
        gap: 0.5rem;
      }
      .dog-photos img {
        width: 88px;
        height: 88px;
        object-fit: cover;
        border-radius: 8px;
      }
      .dog-docs h3,
      .owner-block h3 {
        margin: 0 0 0.35rem;
        font-size: 0.95rem;
      }
      .dog-docs ul {
        margin: 0;
        padding-left: 1.1rem;
        font-size: 0.85rem;
      }
      .owner-block {
        padding-top: 0.75rem;
        border-top: 1px solid var(--line);
      }
      .owner-block p {
        margin: 0.15rem 0;
        font-size: 0.9rem;
      }
      .owner-message {
        display: flex;
        flex-direction: column;
        gap: 0.35rem;
        margin: 0.6rem 0;
        font-size: 0.85rem;
        font-weight: 600;
      }
      .owner-message textarea {
        font-weight: 400;
        padding: 0.55rem 0.7rem;
        border: 1px solid var(--line);
        border-radius: 8px;
        resize: vertical;
      }
      .btn-approve {
        background: var(--accent);
        color: white;
        border: none;
        border-radius: 8px;
        padding: 0.35rem 0.8rem;
        font-size: 0.85rem;
        font-weight: 600;
        cursor: pointer;
      }
      .btn-reject {
        background: transparent;
        border: 1px solid #e53e3e;
        color: #e53e3e;
        border-radius: 8px;
        padding: 0.35rem 0.8rem;
        font-size: 0.85rem;
        font-weight: 600;
        cursor: pointer;
      }
      .muted {
        color: var(--muted);
      }
      .banner.error {
        background: #fde8e8;
        color: #9b1c1c;
        padding: 0.75rem 1rem;
        border-radius: 8px;
        margin-bottom: 1rem;
        font-size: 0.9rem;
      }
    `,
  ],
})
export class AdminComponent implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly fb = inject(FormBuilder);
  private readonly approvals = inject(AdminApprovalReminderService);
  protected readonly walkStatusLabel = walkStatusLabel;
  protected readonly sizeLabel = sizeLabel;
  protected readonly energyLabel = energyLabel;
  protected readonly sociabilityLabel = sociabilityLabel;
  protected readonly sexLabel = sexLabel;
  protected readonly sterilizedLabel = sterilizedLabel;
  protected readonly dangerCategoryLabel = dangerCategoryLabel;
  protected readonly traitLevelLabel = traitLevelLabel;
  protected readonly docTypeLabel = docTypeLabel;
  protected readonly documentStatusLabel = documentStatusLabel;
  protected readonly avatarSrc = dogAvatarSrc;
  protected readonly roleLabel = roleLabel;
  protected readonly assignableRoles = ASSIGNABLE_ROLES;

  protected readonly stats = signal<DashboardStats | null>(null);
  protected readonly pendingDogs = signal<PendingDog[]>([]);
  protected readonly pendingProfiles = signal<PendingProfile[]>([]);
  protected readonly archivedWalks = signal<ArchivedWalk[]>([]);
  protected readonly openReports = signal<OpenReport[]>([]);
  protected readonly invitations = signal<AccountInvitation[]>([]);
  protected readonly userResults = signal<AdminUserAccount[]>([]);
  protected readonly selectedUser = signal<AdminUserAccount | null>(null);
  protected readonly draftRoles = signal<string[]>(['USER']);
  protected readonly loadingPending = signal(false);
  protected readonly loadingProfiles = signal(false);
  protected readonly loadingArchived = signal(false);
  protected readonly loadingInvites = signal(false);
  protected readonly sendingInvite = signal(false);
  protected readonly searchingUsers = signal(false);
  protected readonly userSearchDone = signal(false);
  protected readonly savingRoles = signal(false);
  protected readonly actingWalkId = signal<number | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly inviteMessage = signal<string | null>(null);
  protected readonly roleMessage = signal<string | null>(null);
  protected readonly messageDogId = signal<number | null>(null);
  protected readonly ownerMessageDraft = signal('');
  protected readonly sendingOwnerMessage = signal(false);
  protected readonly ownerConversationId = signal<number | null>(null);
  protected readonly messageSentDogId = signal<number | null>(null);

  protected readonly inviteForm = this.fb.nonNullable.group({
    email: ['', [Validators.required, Validators.email]],
    firstName: [''],
    lastName: [''],
  });

  protected readonly userSearchForm = this.fb.nonNullable.group({
    query: ['', [Validators.required, Validators.minLength(2)]],
  });

  ngOnInit(): void {
    this.loadDashboard();
    this.loadPending();
    this.loadPendingProfiles();
    this.loadArchived();
    this.loadReports();
    this.loadInvitations();
  }

  protected loadInvitations(): void {
    this.loadingInvites.set(true);
    this.http.get<AccountInvitation[]>('/api/admin/invitations').subscribe({
      next: (items) => {
        this.invitations.set(Array.isArray(items) ? items : []);
        this.loadingInvites.set(false);
      },
      error: () => {
        this.invitations.set([]);
        this.loadingInvites.set(false);
      },
    });
  }

  protected sendInvitation(): void {
    if (this.inviteForm.invalid) {
      this.inviteForm.markAllAsTouched();
      return;
    }
    this.sendingInvite.set(true);
    this.error.set(null);
    this.inviteMessage.set(null);
    const raw = this.inviteForm.getRawValue();
    this.http
      .post<InvitationSendResponse>('/api/admin/invitations', {
        email: raw.email,
        firstName: raw.firstName || null,
        lastName: raw.lastName || null,
      })
      .subscribe({
        next: (res) => {
          this.sendingInvite.set(false);
          this.inviteForm.reset();
          this.inviteMessage.set(
            res.status === 'LOGIN_SENT'
              ? `Un lien de connexion a été envoyé à ${res.email}.`
              : `Une invitation a été envoyée à ${res.email}.`,
          );
          this.loadInvitations();
        },
        error: (err) => {
          this.sendingInvite.set(false);
          this.error.set(err?.error?.title || "Impossible d'envoyer l'invitation.");
        },
      });
  }

  protected inviteName(invite: AccountInvitation): string {
    const name = `${invite.firstName ?? ''} ${invite.lastName ?? ''}`.trim();
    return name || invite.email;
  }

  protected searchUsers(): void {
    if (this.userSearchForm.invalid) {
      this.userSearchForm.markAllAsTouched();
      return;
    }
    const query = this.userSearchForm.controls.query.value.trim();
    this.searchingUsers.set(true);
    this.userSearchDone.set(false);
    this.error.set(null);
    this.roleMessage.set(null);
    this.http.get<AdminUserAccount[]>('/api/admin/users', { params: { q: query } }).subscribe({
      next: (items) => {
        const results = Array.isArray(items) ? items : [];
        this.userResults.set(results);
        this.searchingUsers.set(false);
        this.userSearchDone.set(true);
        const selected = this.selectedUser();
        if (selected && !results.some((item) => item.id === selected.id)) {
          this.selectedUser.set(null);
        }
      },
      error: () => {
        this.searchingUsers.set(false);
        this.userSearchDone.set(true);
        this.userResults.set([]);
        this.error.set('Impossible de rechercher les comptes.');
      },
    });
  }

  protected accountName(account: AdminUserAccount): string {
    const name = `${account.firstName ?? ''} ${account.lastName ?? ''}`.trim();
    return name || account.pseudo || account.email;
  }

  protected accountRoles(account: AdminUserAccount): string {
    return (account.roles ?? []).map((role) => roleLabel(role)).join(' · ');
  }

  protected selectUser(account: AdminUserAccount): void {
    this.selectedUser.set(account);
    const roles = new Set(account.roles ?? []);
    roles.add('USER');
    this.draftRoles.set([...roles]);
    this.roleMessage.set(null);
  }

  protected toggleRole(role: string, event: Event): void {
    if (role === 'USER') {
      return;
    }
    const checked = (event.target as HTMLInputElement).checked;
    const next = new Set(this.draftRoles());
    if (checked) {
      next.add(role);
      if (role === 'COMMUNITY_ORG') {
        next.add('MEMBER');
      }
    } else {
      next.delete(role);
    }
    next.add('USER');
    this.draftRoles.set([...next]);
  }

  protected saveRoles(): void {
    const account = this.selectedUser();
    if (!account) {
      return;
    }
    this.savingRoles.set(true);
    this.error.set(null);
    this.roleMessage.set(null);
    this.http
      .put<AdminUserAccount>(`/api/admin/users/${account.id}/roles`, { roles: this.draftRoles() })
      .subscribe({
        next: (updated) => {
          this.savingRoles.set(false);
          this.selectedUser.set(updated);
          this.draftRoles.set([...(updated.roles ?? ['USER'])]);
          this.userResults.set(
            this.userResults().map((item) => (item.id === updated.id ? updated : item)),
          );
          this.roleMessage.set(`Rôles mis à jour pour ${updated.email}.`);
        },
        error: (err) => {
          this.savingRoles.set(false);
          this.error.set(err?.error?.title || err?.error?.detail || 'Impossible de mettre à jour les rôles.');
        },
      });
  }

  protected resendInvitation(id: number): void {
    this.error.set(null);
    this.http.post<InvitationSendResponse>(`/api/admin/invitations/${id}/resend`, {}).subscribe({
      next: (res) => {
        this.inviteMessage.set(`Invitation renvoyée à ${res.email}.`);
        this.loadInvitations();
      },
      error: () => this.error.set("Impossible de renvoyer l'invitation."),
    });
  }

  protected revokeInvitation(id: number): void {
    this.http.post(`/api/admin/invitations/${id}/revoke`, {}).subscribe({
      next: () => this.loadInvitations(),
      error: () => this.error.set("Impossible d'annuler l'invitation."),
    });
  }

  protected loadReports(): void {
    this.http.get<OpenReport[]>('/api/reports/open').subscribe({
      next: (reports) => this.openReports.set(reports),
      error: () => this.openReports.set([]),
    });
  }

  protected decideReport(id: number, decision: string): void {
    this.http.post(`/api/reports/${id}/decide`, { decision }).subscribe({
      next: () => this.loadReports(),
      error: () => this.error.set('Décision de signalement impossible.'),
    });
  }

  private loadDashboard(): void {
    this.http.get<DashboardStats>('/api/admin/dashboard').subscribe({
      next: stats => this.stats.set(stats),
      error: () => this.error.set('Impossible de charger le tableau de bord.'),
    });
  }

  protected loadPending(): void {
    this.loadingPending.set(true);
    this.http.get<PendingDog[]>('/api/admin/dogs/pending').subscribe({
      next: dogs => {
        this.pendingDogs.set(dogs);
        this.loadingPending.set(false);
        this.approvals.refresh();
      },
      error: () => this.loadingPending.set(false),
    });
  }

  protected loadPendingProfiles(): void {
    this.loadingProfiles.set(true);
    this.http.get<PendingProfile[]>('/api/admin/profiles/pending').subscribe({
      next: (profiles) => {
        this.pendingProfiles.set(profiles);
        this.loadingProfiles.set(false);
        this.approvals.refresh();
      },
      error: () => this.loadingProfiles.set(false),
    });
  }

  protected approve(id: number): void {
    this.error.set(null);
    this.http.post(`/api/admin/dogs/${id}/validate`, {}).subscribe({
      next: () => {
        this.loadPending();
        this.loadDashboard();
      },
      error: (err: { error?: { title?: string; detail?: string } }) =>
        this.error.set(err?.error?.title || err?.error?.detail || "Échec de l'approbation."),
    });
  }

  protected reject(id: number): void {
    this.http.post(`/api/admin/dogs/${id}/refuse`, { reason: 'Dossier incomplet' }).subscribe({
      next: () => this.loadPending(),
      error: () => this.error.set('Échec du rejet.'),
    });
  }

  protected ownerRolesLabel(roles: string[] | null | undefined): string {
    if (!roles || roles.length === 0) {
      return '—';
    }
    return roles.map((role) => roleLabel(role)).join(', ');
  }

  protected startOwnerMessage(dogId: number): void {
    this.messageDogId.set(dogId);
    this.ownerMessageDraft.set('');
    this.error.set(null);
  }

  protected cancelOwnerMessage(): void {
    this.messageDogId.set(null);
    this.ownerMessageDraft.set('');
  }

  protected sendOwnerMessage(dog: PendingDog): void {
    const body = this.ownerMessageDraft().trim();
    if (!body) {
      this.error.set('Écrivez un message pour le maître.');
      return;
    }
    this.sendingOwnerMessage.set(true);
    this.error.set(null);
    this.http.post<DogReviewConversation>(`/api/admin/dogs/${dog.id}/conversation`, {}).subscribe({
      next: (conversation) => {
        this.http
          .post(`/api/messaging/conversations/${conversation.id}/messages`, { body })
          .subscribe({
            next: () => {
              this.sendingOwnerMessage.set(false);
              this.ownerConversationId.set(conversation.id);
              this.messageSentDogId.set(dog.id);
              this.messageDogId.set(null);
              this.ownerMessageDraft.set('');
            },
            error: () => {
              this.sendingOwnerMessage.set(false);
              this.error.set('Envoi du message impossible.');
            },
          });
      },
      error: () => {
        this.sendingOwnerMessage.set(false);
        this.error.set('Impossible d’ouvrir la conversation avec le maître.');
      },
    });
  }

  protected approveProfile(userId: number): void {
    this.http.post(`/api/admin/profiles/${userId}/validate`, {}).subscribe({
      next: () => this.loadPendingProfiles(),
      error: () => this.error.set("Échec de l'approbation du profil."),
    });
  }

  protected rejectProfile(userId: number): void {
    this.http
      .post(`/api/admin/profiles/${userId}/refuse`, { reason: 'Informations à corriger' })
      .subscribe({
        next: () => this.loadPendingProfiles(),
        error: () => this.error.set('Échec du rejet du profil.'),
      });
  }

  protected loadArchived(): void {
    this.loadingArchived.set(true);
    this.http.get<ArchivedWalk[]>('/api/admin/walks/archived').subscribe({
      next: (walks) => {
        this.archivedWalks.set(walks);
        this.loadingArchived.set(false);
      },
      error: () => {
        this.loadingArchived.set(false);
        this.error.set('Impossible de charger les balades archivées.');
      },
    });
  }

  protected deleteWalk(walk: ArchivedWalk): void {
    if (walk.bookedCount > 0 || this.actingWalkId() != null) {
      return;
    }
    if (!confirm(`Supprimer définitivement « ${walk.title} » ?`)) {
      return;
    }
    this.actingWalkId.set(walk.id);
    this.http.delete(`/api/admin/walks/${walk.id}`).subscribe({
      next: () => {
        this.actingWalkId.set(null);
        this.loadArchived();
        this.loadDashboard();
      },
      error: (err) => {
        this.actingWalkId.set(null);
        this.error.set(err?.error?.message || 'Suppression impossible.');
      },
    });
  }
}
