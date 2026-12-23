// Liste, création et édition de chiens — champs sensibles → revalidation admin.
import { Component, HostListener, OnInit, computed, inject, signal, ChangeDetectionStrategy } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { HttpClient } from '@angular/common/http';
import { Dog, DogDocument, DogRequest } from '../../models/dog';
import { BreedService } from '../../services/breed.service';
import { DOG_AVATAR_KEYS, dogAvatarLabel, dogAvatarSrc } from '../../shared/dog-avatar';
import { docTypeLabel, documentStatusLabel, dossierStatusLabel } from '../../shared/labels';
import { forkJoin } from 'rxjs';
import {
  PhotoItem,
  PhotoUploaderComponent,
} from '../../shared/photo-uploader/photo-uploader.component';

@Component({
  selector: 'app-dogs',
  standalone: true,
  imports: [ReactiveFormsModule, PhotoUploaderComponent],
  template: `
    <div class="dogs-page">
      <header class="page-header">
        <h1>Mes chiens</h1>
        <p class="subtitle">
          Éditez la fiche librement. Race, taille, énergie, sociabilité, danger et identité
          nécessitent une nouvelle validation admin.
        </p>
        @if (!formOpen() && !editingId()) {
          <button type="button" class="btn-add" (click)="openCreate()">Ajouter un chien</button>
        }
      </header>

      @if (error()) {
        <p class="banner error" role="alert">{{ error() }}</p>
      }
      @if (info()) {
        <p class="banner info" role="status">{{ info() }}</p>
      }

      @if (formOpen() || editingId()) {
      <section class="panel">
        <h2>{{ editingId() ? 'Modifier ' + (editingName() || 'le chien') : 'Ajouter un chien' }}</h2>
        <form [formGroup]="form" (ngSubmit)="save()" class="form">
          <div class="form-row">
            <label>
              Nom
              <input formControlName="name" type="text" autocomplete="off" />
            </label>
            <label class="breed-field">
              Race
              <div class="breed-combo">
                <input
                  formControlName="breed"
                  type="text"
                  placeholder="Rechercher une race…"
                  autocomplete="off"
                  role="combobox"
                  [attr.aria-expanded]="breedMenuOpen()"
                  aria-autocomplete="list"
                  aria-controls="breed-listbox"
                  (focus)="openBreedMenu()"
                  (input)="onBreedInput($event)"
                  (keydown)="onBreedKeydown($event)"
                />
                @if (breedMenuOpen()) {
                  <ul
                    id="breed-listbox"
                    class="breed-dropdown"
                    role="listbox"
                    (mousedown)="$event.preventDefault()"
                  >
                    @if (breedsLoading()) {
                      <li class="breed-empty">Chargement…</li>
                    } @else if (filteredBreeds().length === 0) {
                      <li class="breed-empty">Aucune race trouvée</li>
                    } @else {
                      @for (breed of filteredBreeds(); track breed) {
                        <li
                          role="option"
                          class="breed-option"
                          [class.active]="breed === form.controls.breed.value"
                          (click)="selectBreed(breed)"
                        >
                          {{ breed }}
                        </li>
                      }
                    }
                  </ul>
                }
              </div>
              @if (breedsLoading() && !breedMenuOpen()) {
                <span class="field-hint">Chargement des races…</span>
              }
            </label>
          </div>
          <div class="form-row">
            <label>
              Sexe
              <select formControlName="sex">
                <option value="MALE">Mâle</option>
                <option value="FEMALE">Femelle</option>
              </select>
            </label>
            <label>
              Taille
              <select formControlName="sizeCategory">
                <option value="TINY">Très petit</option>
                <option value="SMALL">Petit</option>
                <option value="MEDIUM">Moyen</option>
                <option value="LARGE">Grand</option>
                <option value="GIANT">Très grand</option>
              </select>
            </label>
          </div>
          <div class="form-row">
            <label>
              Énergie
              <select formControlName="energyLevel">
                <option value="VERY_LOW">Très basse</option>
                <option value="LOW">Basse</option>
                <option value="MEDIUM">Moyenne</option>
                <option value="HIGH">Haute</option>
                <option value="VERY_HIGH">Très haute</option>
              </select>
            </label>
            <label>
              Sociabilité chiens
              <select formControlName="sociabilityDogs">
                <option value="EXCELLENT">Excellente</option>
                <option value="GOOD">Bonne</option>
                <option value="AVERAGE">Moyenne</option>
                <option value="FRAGILE">Fragile</option>
                <option value="UNKNOWN">Inconnue</option>
              </select>
            </label>
          </div>
          <div class="form-row">
            <label>
              Sociabilité humains
              <select formControlName="sociabilityHumans">
                <option value="EXCELLENT">Excellente</option>
                <option value="GOOD">Bonne</option>
                <option value="AVERAGE">Moyenne</option>
                <option value="FRAGILE">Fragile</option>
                <option value="UNKNOWN">Inconnue</option>
              </select>
            </label>
            <label>
              Catégorie danger
              <select formControlName="dangerCategory">
                <option value="">Aucune</option>
                <option value="1">Catégorie 1</option>
                <option value="2">Catégorie 2</option>
              </select>
            </label>
          </div>
          <div class="form-row">
            <label>
              Poids (kg)
              <input formControlName="weightKg" type="number" min="0" step="0.1" />
            </label>
            <label>
              N° identification
              <input formControlName="identificationNumber" type="text" autocomplete="off" />
            </label>
          </div>
          <label>
            Notes d’attention
            <textarea formControlName="attentionNotes" rows="2"></textarea>
          </label>
          <label class="check">
            <input formControlName="sterilized" type="checkbox" />
            Stérilisé
          </label>
          <fieldset class="avatar-picker">
            <legend>Avatar (affiché sur les balades)</legend>
            <p class="field-hint">Choisissez un sticker parmi 20 — distinct des photos du dossier.</p>
            <div class="avatar-grid" role="listbox" aria-label="Choix d’avatar">
              @for (key of avatarKeys; track key) {
                <button
                  type="button"
                  class="avatar-option"
                  role="option"
                  [class.selected]="form.controls.avatarKey.value === key"
                  [attr.aria-selected]="form.controls.avatarKey.value === key"
                  [attr.title]="avatarLabel(key)"
                  (click)="form.controls.avatarKey.setValue(key)"
                >
                  <img [src]="avatarSrc(key)" [alt]="avatarLabel(key)" />
                  <span class="avatar-name">{{ avatarLabel(key) }}</span>
                </button>
              }
            </div>
          </fieldset>
          <p class="field-hint sensitive-hint">
            Sensibles (validation admin) : race, sexe, stérilisation, taille, énergie, sociabilité,
            danger, n° ID. Libres : nom, poids, notes, photos, avatar.
          </p>
          <div class="form-actions">
            <button type="submit" [disabled]="form.invalid || saving()">
              {{ editingId() ? 'Enregistrer les modifications' : 'Enregistrer' }}
            </button>
            <button type="button" class="btn-ghost" (click)="cancelEdit()">Annuler</button>
          </div>
        </form>
      </section>
      }

      <section class="panel">
        <div class="panel-head">
          <h2>Chiens</h2>
          <button type="button" class="btn-ghost" (click)="reload()">Actualiser</button>
        </div>
        @if (loading()) {
          <p class="muted">Chargement…</p>
        } @else if (dogs().length === 0) {
          <p class="muted">Aucun chien.</p>
        } @else {
          <ul class="dog-list">
            @for (dog of dogs(); track dog.id) {
              <li class="dog-card">
                <div class="dog-top">
                  <img class="thumb avatar-thumb" [src]="avatarSrc(dog.avatarKey)" [alt]="dog.name" />
                  <div class="dog-meta">
                    <strong>{{ dog.name }}</strong>
                    <span>{{ dog.breed }} · {{ sizeLabel(dog.sizeCategory) }}</span>
                    <span class="status" [attr.data-status]="dog.dossierStatus">{{
                      statusLabel(dog.dossierStatus)
                    }}</span>
                    @if (dog.dossierStatus === 'PENDING') {
                      <span class="review-hint">En attente d’approbation admin</span>
                    }
                    @if (dog.dossierStatus === 'REFUSED' && dog.refusalReason) {
                      <span class="review-hint refuse">{{ dog.refusalReason }}</span>
                    }
                    @if (dog.dossierStatus === 'VALIDATED' && dog.documentsDueAt) {
                      <span class="review-hint">
                        Validé sous réserve : déposez les documents avant le {{ formatDueDate(dog.documentsDueAt) }}
                      </span>
                    }
                  </div>
                  <div class="actions">
                    <button type="button" class="btn-ghost" (click)="startEdit(dog)">Modifier</button>
                    @if (dog.dossierStatus === 'DRAFT') {
                      <button type="button" class="btn-ghost" (click)="submit(dog.id)">Soumettre</button>
                    }
                    <button type="button" class="btn-danger" (click)="remove(dog.id)">Supprimer</button>
                  </div>
                </div>
                <app-photo-uploader
                  [title]="'Photos de ' + dog.name + ' (dossier)'"
                  [uploadUrl]="'/api/dogs/' + dog.id + '/photos'"
                  [initialPhotos]="dog.photos ?? []"
                  (photosChange)="onDogPhotos(dog.id, $event)"
                />
                <div class="dog-docs">
                  <h3>Documents du dossier</h3>
                  <p class="field-hint">
                    La vaccination et l’assurance RC restent nécessaires pour inscrire le chien aux
                    balades. Une validation peut être accordée sous réserve de les fournir sous huit
                    jours.
                  </p>
                  @for (docType of requiredDocTypes; track docType) {
                    <div class="doc-row">
                      <strong>{{ docTypeLabel(docType) }}</strong>
                      @if (documentOf(dog.id, docType); as doc) {
                        <span>
                          {{ documentStatusLabel(doc.status) }}
                          @if (doc.expiresAt) {
                            · expire le {{ doc.expiresAt }}
                          }
                        </span>
                        @if (doc.signedUrl) {
                          <a [href]="doc.signedUrl" target="_blank" rel="noopener">Télécharger</a>
                        }
                      } @else {
                        <span class="muted">Non déposé</span>
                      }
                      <label>
                        Date d’expiration
                        <input
                          type="date"
                          [min]="todayIso"
                          [value]="docExpiry(dog.id, docType)"
                          (change)="setDocExpiry(dog.id, docType, $event)"
                        />
                      </label>
                      <label class="doc-file">
                        <span class="doc-file-btn">
                          {{ documentOf(dog.id, docType) ? 'Remplacer le document' : 'Ajouter un document' }}
                        </span>
                        <input
                          type="file"
                          accept="application/pdf,image/jpeg,image/png"
                          (change)="uploadDocument(dog.id, docType, $event)"
                        />
                      </label>
                      <span class="doc-file-hint">PDF, JPEG ou PNG</span>
                    </div>
                  }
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
      .dogs-page {
        max-width: 28rem;
        margin: 0 auto;
        padding: 1.1rem 1rem 1.5rem;
      }
      .page-header {
        margin-bottom: 1.1rem;
      }
      h1 {
        font-family: var(--font-display);
        margin: 0 0 0.25rem;
        color: var(--forest-deep);
      }
      .subtitle {
        color: var(--muted);
        margin: 0 0 0.85rem;
        font-size: 0.92rem;
      }
      .btn-add {
        display: inline-block;
        white-space: nowrap;
        background: var(--forest);
        color: var(--on-forest);
        border: none;
        border-radius: var(--radius-pill);
        padding: 0.55rem 1.1rem;
        font-size: 0.9rem;
        font-weight: 700;
        font-family: var(--font-display);
        cursor: pointer;
        box-shadow: var(--shadow-sm);
      }
      .btn-add:hover {
        filter: brightness(1.05);
      }
      .panel {
        background: var(--surface);
        border-radius: var(--radius-md);
        padding: 1.15rem;
        margin-bottom: 1rem;
        border: 1px solid var(--line);
        box-shadow: var(--shadow-sm);
        overflow: visible;
      }
      .panel h2 {
        margin: 0 0 0.85rem;
        font-size: 1.05rem;
        color: var(--forest-deep);
      }
      .form-row {
        display: grid;
        grid-template-columns: 1fr 1fr;
        gap: 0.75rem;
      }
      .breed-field {
        position: relative;
        z-index: 5;
      }
      .breed-combo {
        position: relative;
      }
      .breed-dropdown {
        position: absolute;
        left: 0;
        right: 0;
        top: calc(100% + 4px);
        z-index: 30;
        margin: 0;
        padding: 0.35rem;
        list-style: none;
        max-height: 12.5rem;
        overflow-y: auto;
        overscroll-behavior: contain;
        background: var(--surface);
        border: 1px solid var(--line);
        border-radius: var(--radius-sm);
        box-shadow: var(--shadow-md);
      }
      .breed-option {
        padding: 0.5rem 0.65rem;
        border-radius: 8px;
        font-size: 0.88rem;
        font-weight: 600;
        color: var(--ink);
        cursor: pointer;
      }
      .breed-option:hover,
      .breed-option.active {
        background: var(--forest-soft);
        color: var(--forest-deep);
      }
      .breed-empty {
        padding: 0.55rem 0.65rem;
        font-size: 0.82rem;
        font-weight: 500;
        color: var(--muted);
      }
      label {
        display: grid;
        gap: 0.35rem;
        margin-bottom: 0.75rem;
        font-size: 0.9rem;
        font-weight: 600;
      }
      label.check {
        display: flex;
        align-items: center;
        gap: 0.5rem;
        font-weight: 500;
      }
      input,
      select,
      textarea {
        padding: 0.55rem 0.7rem;
        border: 1px solid var(--line);
        border-radius: var(--radius-sm);
        font: inherit;
        background: var(--bg);
        width: 100%;
        box-sizing: border-box;
      }
      .field-hint {
        font-size: 0.72rem;
        font-weight: 500;
        color: var(--muted);
      }
      .sensitive-hint {
        margin: 0 0 0.85rem;
        line-height: 1.35;
      }
      .form-actions {
        display: flex;
        flex-wrap: wrap;
        gap: 0.55rem;
      }
      button {
        border: 0;
        border-radius: var(--radius-pill);
        padding: 0.7rem 1.1rem;
        background: var(--cta);
        color: var(--on-cta);
        font-weight: 700;
        font-family: var(--font-display);
        cursor: pointer;
      }
      .btn-ghost {
        background: transparent;
        color: var(--forest);
        border: 1px solid var(--forest-soft);
      }
      .btn-danger {
        background: transparent;
        color: var(--danger);
        border: 1px solid #e8b4b0;
      }
      .panel-head {
        display: flex;
        justify-content: space-between;
        align-items: center;
        margin-bottom: 0.5rem;
      }
      .panel-head h2 {
        margin: 0;
      }
      .dog-list {
        list-style: none;
        margin: 0;
        padding: 0;
        display: flex;
        flex-direction: column;
        gap: 1rem;
      }
      .dog-card {
        padding: 0.85rem 0 0.25rem;
        border-bottom: 1px solid var(--line);
      }
      .dog-top {
        display: flex;
        align-items: flex-start;
        gap: 0.75rem;
        margin-bottom: 0.35rem;
      }
      .thumb {
        width: 3.4rem;
        height: 3.4rem;
        border-radius: 999px;
        object-fit: contain;
        flex-shrink: 0;
        background: transparent;
        filter: drop-shadow(0 2px 4px rgba(28, 58, 34, 0.16));
      }
      .avatar-picker {
        margin: 0.35rem 0 0.75rem;
        padding: 0.75rem 0.85rem;
        border: 1px solid var(--line);
        border-radius: var(--radius-md);
        background: color-mix(in srgb, var(--surface) 92%, var(--bg));
      }
      .avatar-picker legend {
        font-family: var(--font-display);
        font-weight: 800;
        color: var(--forest-deep);
        padding: 0 0.25rem;
      }
      .avatar-grid {
        display: grid;
        grid-template-columns: repeat(5, minmax(0, 1fr));
        gap: 0.45rem;
        margin-top: 0.55rem;
      }
      .avatar-option {
        margin: 0;
        padding: 0.25rem 0.15rem 0.35rem;
        border: 2px solid transparent;
        border-radius: 14px;
        background: #fff;
        cursor: pointer;
        box-shadow: none;
        display: flex;
        flex-direction: column;
        align-items: center;
        gap: 0.15rem;
      }
      .avatar-option img {
        width: 100%;
        aspect-ratio: 1;
        object-fit: contain;
        display: block;
      }
      .avatar-name {
        font-size: 0.58rem;
        font-weight: 700;
        color: var(--muted);
        line-height: 1.1;
        text-align: center;
      }
      .avatar-option.selected .avatar-name {
        color: var(--forest-deep);
      }
      .avatar-option.selected {
        border-color: var(--cta);
        box-shadow: 0 0 0 2px color-mix(in srgb, var(--cta) 28%, transparent);
      }
      .avatar-option:hover {
        border-color: color-mix(in srgb, var(--forest) 35%, transparent);
      }
      .dog-meta {
        flex: 1;
        display: grid;
        gap: 0.2rem;
        min-width: 0;
      }
      .dog-list span {
        color: var(--muted);
        font-size: 0.85rem;
      }
      .status {
        font-weight: 700;
        font-size: 0.78rem !important;
      }
      .status[data-status='VALIDATED'] {
        color: var(--forest);
      }
      .status[data-status='PENDING'] {
        color: var(--warn, #b7791f);
      }
      .status[data-status='REFUSED'],
      .status[data-status='EXPIRED'] {
        color: var(--danger);
      }
      .review-hint {
        font-size: 0.78rem !important;
        color: var(--warn, #b7791f) !important;
      }
      .review-hint.refuse {
        color: var(--danger) !important;
      }
      .actions {
        display: flex;
        flex-direction: column;
        gap: 0.35rem;
        align-items: stretch;
        flex-shrink: 0;
      }
      .actions button {
        padding: 0.4rem 0.7rem;
        font-size: 0.78rem;
      }
      .muted {
        color: var(--muted);
      }
      .banner.error {
        background: #fde8e8;
        color: var(--danger);
        padding: 0.75rem 1rem;
        border-radius: var(--radius-sm);
      }
      .banner.info {
        background: #e8f2e8;
        color: var(--forest-deep);
        padding: 0.75rem 1rem;
        border-radius: var(--radius-sm);
      }
      .dog-docs {
        margin-top: 0.85rem;
        display: flex;
        flex-direction: column;
        gap: 0.55rem;
      }
      .dog-docs h3 {
        margin: 0;
        font-size: 0.95rem;
        color: var(--forest-deep);
      }
      .doc-row {
        display: flex;
        flex-direction: column;
        gap: 0.3rem;
        padding: 0.55rem 0.65rem;
        border: 1px solid var(--line);
        border-radius: var(--radius-sm);
        background: var(--bg, #fff);
      }
      .doc-row label {
        display: flex;
        flex-direction: column;
        gap: 0.2rem;
        font-size: 0.8rem;
      }
      .doc-row input[type='date'] {
        font: inherit;
        padding: 0.35rem 0.45rem;
        border: 1px solid var(--line);
        border-radius: var(--radius-sm);
      }
      .doc-row label.doc-file {
        position: relative;
        display: inline-flex;
        flex-direction: row;
        align-items: center;
        align-self: flex-start;
        gap: 0;
        margin-top: 0.15rem;
      }
      .dog-list .doc-file-btn {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        min-height: 2.15rem;
        padding: 0.45rem 1rem;
        border: none;
        border-radius: var(--radius-pill);
        background: var(--forest);
        color: var(--on-forest);
        font-family: var(--font-display);
        font-size: 0.82rem;
        font-weight: 700;
        line-height: 1.2;
        white-space: nowrap;
        cursor: pointer;
        box-shadow: var(--shadow-sm);
      }
      .doc-file:hover .doc-file-btn {
        filter: brightness(1.05);
      }
      .doc-file:focus-within .doc-file-btn {
        outline: 2px solid var(--cta);
        outline-offset: 2px;
      }
      .doc-file input[type='file'] {
        position: absolute;
        inset: 0;
        width: 100%;
        height: 100%;
        opacity: 0;
        cursor: pointer;
        font-size: 0;
      }
      .doc-file-hint {
        color: var(--muted);
        font-size: 0.75rem;
      }
      @media (max-width: 480px) {
        .form-row {
          grid-template-columns: 1fr;
        }
      }
    `,
  ],
})
export class DogsComponent implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly fb = inject(FormBuilder);
  private readonly breedsApi = inject(BreedService);

  protected readonly dogs = signal<Dog[]>([]);
  protected readonly error = signal<string | null>(null);
  protected readonly requiredDocTypes = ['VACCINATION', 'INSURANCE'] as const;
  protected readonly documentsByDog = signal<Record<number, DogDocument[]>>({});
  private readonly docExpiries = signal<Record<string, string>>({});
  protected readonly docTypeLabel = docTypeLabel;
  protected readonly documentStatusLabel = documentStatusLabel;
  protected readonly todayIso = DogsComponent.localToday();
  protected readonly info = signal<string | null>(null);
  protected readonly loading = signal(false);
  protected readonly saving = signal(false);
  protected readonly breeds = signal<string[]>([]);
  protected readonly breedsLoading = signal(true);
  protected readonly breedQuery = signal('');
  protected readonly breedMenuOpen = signal(false);
  protected readonly editingId = signal<number | null>(null);
  protected readonly editingName = signal<string | null>(null);
  /** Formulaire d’ajout / édition — fermé par défaut. */
  protected readonly formOpen = signal(false);
  private editingSnapshot: Dog | null = null;

  protected readonly filteredBreeds = computed(() => {
    const q = this.breedQuery().trim().toLowerCase();
    const all = this.breeds();
    if (!q) {
      return all;
    }
    return all.filter((b) => b.toLowerCase().includes(q));
  });

  @HostListener('document:click', ['$event'])
  onDocumentClick(event: MouseEvent): void {
    const target = event.target as HTMLElement | null;
    if (!target?.closest('.breed-field')) {
      this.breedMenuOpen.set(false);
    }
  }

  protected readonly avatarKeys = DOG_AVATAR_KEYS;

  protected readonly form = this.fb.nonNullable.group({
    name: ['', Validators.required],
    breed: ['', Validators.required],
    sex: ['MALE', Validators.required],
    sterilized: [false],
    sizeCategory: ['MEDIUM', Validators.required],
    energyLevel: ['MEDIUM', Validators.required],
    sociabilityDogs: ['GOOD', Validators.required],
    sociabilityHumans: ['GOOD', Validators.required],
    dangerCategory: [''],
    weightKg: [null as number | null],
    identificationNumber: [''],
    attentionNotes: [''],
    avatarKey: ['01', Validators.required],
  });

  protected avatarSrc(key: string | null | undefined): string {
    return dogAvatarSrc(key);
  }

  protected avatarLabel(key: string | null | undefined): string {
    return dogAvatarLabel(key);
  }

  ngOnInit(): void {
    this.reload();
    this.breedsApi.listBreeds().subscribe({
      next: (list) => {
        this.breeds.set(list);
        this.breedsLoading.set(false);
      },
      error: () => this.breedsLoading.set(false),
    });
  }

  protected openBreedMenu(): void {
    this.breedQuery.set(this.form.controls.breed.value || '');
    this.breedMenuOpen.set(true);
  }

  protected onBreedInput(event: Event): void {
    this.breedQuery.set((event.target as HTMLInputElement).value);
    this.breedMenuOpen.set(true);
  }

  protected selectBreed(breed: string): void {
    this.form.controls.breed.setValue(breed);
    this.breedQuery.set(breed);
    this.breedMenuOpen.set(false);
  }

  protected onBreedKeydown(event: KeyboardEvent): void {
    if (event.key === 'Escape') {
      this.breedMenuOpen.set(false);
      return;
    }
    if (event.key === 'ArrowDown') {
      this.breedMenuOpen.set(true);
    }
  }

  protected onDogPhotos(dogId: number, photos: PhotoItem[]): void {
    this.dogs.update((list) => list.map((d) => (d.id === dogId ? { ...d, photos } : d)));
  }

  protected statusLabel(status: string): string {
    return dossierStatusLabel(status);
  }

  protected formatDueDate(value: string | null | undefined): string {
    if (!value) {
      return '';
    }
    const [year, month, day] = value.split('-').map(Number);
    if (!year || !month || !day) {
      return value;
    }
    return new Date(year, month - 1, day).toLocaleDateString('fr-FR', {
      day: 'numeric',
      month: 'long',
      year: 'numeric',
    });
  }

  protected sizeLabel(size: string): string {
    switch (size) {
      case 'TINY':
        return 'Très petit';
      case 'SMALL':
        return 'Petit';
      case 'MEDIUM':
        return 'Moyen';
      case 'LARGE':
        return 'Grand';
      case 'GIANT':
        return 'Très grand';
      default:
        return size;
    }
  }

  private static localToday(): string {
    const now = new Date();
    const month = String(now.getMonth() + 1).padStart(2, '0');
    const day = String(now.getDate()).padStart(2, '0');
    return `${now.getFullYear()}-${month}-${day}`;
  }

  protected reload(): void {
    this.loading.set(true);
    this.error.set(null);
    this.http.get<Dog[]>('/api/dogs').subscribe({
      next: (dogs) => {
        this.dogs.set(dogs);
        this.loading.set(false);
        this.loadDocuments(dogs);
      },
      error: () => {
        this.error.set('Impossible de charger les chiens.');
        this.loading.set(false);
      },
    });
  }

  protected documentOf(dogId: number, docType: string): DogDocument | undefined {
    return (this.documentsByDog()[dogId] ?? []).find((doc) => doc.docType === docType);
  }

  protected docExpiry(dogId: number, docType: string): string {
    return this.docExpiries()[dogId + ':' + docType] ?? this.documentOf(dogId, docType)?.expiresAt ?? '';
  }

  protected setDocExpiry(dogId: number, docType: string, event: Event): void {
    const value = (event.target as HTMLInputElement).value;
    this.docExpiries.update((current) => ({ ...current, [dogId + ':' + docType]: value }));
  }

  protected uploadDocument(dogId: number, docType: string, event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    const expiresAt = this.docExpiry(dogId, docType);
    if (!file) {
      return;
    }
    if (!expiresAt) {
      this.error.set('Indiquez la date d’expiration avant de déposer le document.');
      input.value = '';
      return;
    }
    const body = new FormData();
    body.append('file', file);
    this.error.set(null);
    this.http
      .post<DogDocument>(
        `/api/dogs/${dogId}/documents/upload?docType=${encodeURIComponent(docType)}&expiresAt=${encodeURIComponent(expiresAt)}`,
        body,
      )
      .subscribe({
        next: (doc) => {
          this.documentsByDog.update((current) => {
            const others = (current[dogId] ?? []).filter((item) => item.docType !== doc.docType);
            return { ...current, [dogId]: [...others, doc] };
          });
                          this.info.set(this.docTypeLabel(doc.docType) + ' enregistré.');
          input.value = '';
        },
        error: (err: { error?: { title?: string; detail?: string } }) => {
          this.error.set(err?.error?.title || err?.error?.detail || 'Dépôt du document impossible.');
          input.value = '';
        },
      });
  }

  private loadDocuments(dogs: Dog[]): void {
    if (dogs.length === 0) {
      this.documentsByDog.set({});
      return;
    }
    forkJoin(dogs.map((dog) => this.http.get<DogDocument[]>(`/api/dogs/${dog.id}/documents`))).subscribe({
      next: (lists) => {
        const next: Record<number, DogDocument[]> = {};
        dogs.forEach((dog, index) => {
          next[dog.id] = lists[index] ?? [];
        });
        this.documentsByDog.set(next);
      },
      error: () => this.error.set('Impossible de charger les documents.'),
    });
  }

  protected openCreate(): void {
    this.editingId.set(null);
    this.editingName.set(null);
    this.editingSnapshot = null;
    this.resetForm();
    this.formOpen.set(true);
    this.error.set(null);
    this.info.set(null);
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  protected startEdit(dog: Dog): void {
    this.editingId.set(dog.id);
    this.editingName.set(dog.name);
    this.editingSnapshot = dog;
    this.formOpen.set(true);
    this.info.set(null);
    this.error.set(null);
    this.breedQuery.set(dog.breed);
    this.form.reset({
      name: dog.name,
      breed: dog.breed,
      sex: dog.sex || 'MALE',
      sterilized: !!dog.sterilized,
      sizeCategory: dog.sizeCategory || 'MEDIUM',
      energyLevel: dog.energyLevel || 'MEDIUM',
      sociabilityDogs: dog.sociabilityDogs || 'GOOD',
      sociabilityHumans: dog.sociabilityHumans || 'GOOD',
      dangerCategory: dog.dangerCategory ?? '',
      weightKg: dog.weightKg ?? null,
      identificationNumber: dog.identificationNumber ?? '',
      attentionNotes: dog.attentionNotes ?? '',
      avatarKey: dog.avatarKey || '01',
    });
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  protected cancelEdit(): void {
    this.editingId.set(null);
    this.editingName.set(null);
    this.editingSnapshot = null;
    this.formOpen.set(false);
    this.breedMenuOpen.set(false);
    this.resetForm();
  }

  protected save(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const body = this.toRequest();
    const id = this.editingId();
    this.saving.set(true);
    this.error.set(null);
    this.info.set(null);

    const req$ = id
      ? this.http.put<Dog>(`/api/dogs/${id}`, body)
      : this.http.post<Dog>('/api/dogs', body);

    req$.subscribe({
      next: (dog) => {
        this.saving.set(false);
        if (id && dog.dossierStatus === 'PENDING') {
          this.info.set(
            `Modifications de ${dog.name} enregistrées. Une validation admin est requise (champs sensibles).`,
          );
        } else if (id) {
          this.info.set(`Fiche de ${dog.name} mise à jour.`);
        }
        this.cancelEdit();
        this.reload();
      },
      error: () => {
        this.saving.set(false);
        this.error.set(id ? 'Modification impossible.' : 'Création impossible.');
      },
    });
  }

  protected submit(id: number): void {
    this.http.post(`/api/dogs/${id}/submit`, {}).subscribe({
      next: () => {
        this.info.set('Dossier soumis. Votre demande est en cours d’examen.');
        this.reload();
      },
      error: (err: { error?: { title?: string; detail?: string } }) =>
        this.error.set(err?.error?.title || err?.error?.detail || 'Soumission impossible.'),
    });
  }

  protected remove(id: number): void {
    this.http.delete(`/api/dogs/${id}`).subscribe({
      next: () => {
        if (this.editingId() === id) {
          this.cancelEdit();
        }
        this.reload();
      },
      error: () => this.error.set('Suppression impossible.'),
    });
  }

  private toRequest(): DogRequest {
    const v = this.form.getRawValue();
    const snap = this.editingSnapshot;
    return {
      name: v.name,
      breed: v.breed,
      sex: v.sex,
      sterilized: v.sterilized,
      sizeCategory: v.sizeCategory,
      energyLevel: v.energyLevel,
      sociabilityDogs: v.sociabilityDogs,
      sociabilityHumans: v.sociabilityHumans,
      dangerCategory: v.dangerCategory || null,
      weightKg: v.weightKg,
      identificationNumber: v.identificationNumber || null,
      attentionNotes: v.attentionNotes || null,
      avatarKey: v.avatarKey || '01',
      // Préserver les champs non édités dans le formulaire
      birthDate: snap?.birthDate ?? null,
      recallLevel: snap?.recallLevel ?? null,
      leashPulling: snap?.leashPulling ?? null,
    };
  }

  private resetForm(): void {
    this.breedQuery.set('');
    this.form.reset({
      name: '',
      breed: '',
      sex: 'MALE',
      sterilized: false,
      sizeCategory: 'MEDIUM',
      energyLevel: 'MEDIUM',
      sociabilityDogs: 'GOOD',
      sociabilityHumans: 'GOOD',
      dangerCategory: '',
      weightKg: null,
      identificationNumber: '',
      attentionNotes: '',
      avatarKey: '01',
    });
  }
}
