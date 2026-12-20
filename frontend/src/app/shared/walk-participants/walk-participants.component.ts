// Stack d’avatars stickers chiens (+ pseudos staff si fournis) — style mockup.
import { Component, Input, ChangeDetectionStrategy } from '@angular/core';
import { dogAvatarSrc } from '../dog-avatar';

export interface WalkParticipantDogView {
  dogId: number;
  name: string;
  avatarKey?: string | null;
  /** @deprecated préfère avatarKey (stickers). */
  avatarUrl?: string | null;
}

@Component({
  selector: 'app-walk-participants',
  standalone: true,
  template: `
    @if (hasDogs() || names !== null && names !== undefined) {
      <div class="participants" aria-label="Chiens inscrits">
        @if (hasDogs()) {
          <ul class="avatar-stack" role="list">
            @for (dog of visibleDogs(); track dog.dogId; let i = $index) {
              <li class="avatar" [style.z-index]="20 - i" [attr.title]="dog.name">
                <img [src]="avatarSrc(dog)" [alt]="dog.name" />
              </li>
            }
            @if (extraCount() > 0) {
              <li class="avatar more" [style.z-index]="1" title="Autres chiens">
                <span class="more-fallback">+{{ extraCount() }}</span>
              </li>
            }
          </ul>
          <span class="dogs-caption">
            @if (dogs!.length === 1) {
              avec {{ dogs![0].name }}
            } @else {
              {{ dogs!.length }} chiens
            }
          </span>
        } @else if (names !== null && names !== undefined) {
          <span class="part-label">Participants</span>
          @if (names.length === 0) {
            <span class="part-empty">Aucun inscrit</span>
          } @else {
            <ul class="part-list">
              @for (name of names; track name) {
                <li class="part-pill">{{ formatName(name) }}</li>
              }
            </ul>
          }
        }
      </div>
    }
  `,
  changeDetection: ChangeDetectionStrategy.Eager,
  styles: [
    `
      .participants {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 0.45rem 0.55rem;
        margin-top: 0.55rem;
      }
      .avatar-stack {
        display: flex;
        align-items: center;
        list-style: none;
        margin: 0;
        padding: 0;
      }
      .avatar {
        width: 2.35rem;
        height: 2.35rem;
        margin-left: -0.55rem;
        border-radius: 999px;
        overflow: visible;
        background: transparent;
        position: relative;
        filter: drop-shadow(0 2px 3px rgba(28, 58, 34, 0.18));
      }
      .avatar:first-child {
        margin-left: 0;
      }
      .avatar img {
        width: 100%;
        height: 100%;
        object-fit: contain;
        display: block;
      }
      .more-fallback {
        width: 100%;
        height: 100%;
        display: grid;
        place-items: center;
        border-radius: 999px;
        background: var(--forest-deep);
        color: #fff;
        font-size: 0.68rem;
        font-weight: 800;
        border: 2px solid #fff;
      }
      .dogs-caption {
        font-size: 0.8rem;
        font-weight: 700;
        color: var(--forest-deep);
      }
      :host-context(.bw-card-hero) .dogs-caption {
        color: color-mix(in srgb, #fff 88%, transparent);
      }
      .part-label {
        font-size: 0.72rem;
        font-weight: 700;
        letter-spacing: 0.02em;
        text-transform: uppercase;
        color: var(--muted);
      }
      .part-empty {
        font-size: 0.78rem;
        color: var(--muted);
      }
      .part-list {
        display: flex;
        flex-wrap: wrap;
        gap: 0.28rem;
        list-style: none;
        margin: 0;
        padding: 0;
      }
      .part-pill {
        font-size: 0.75rem;
        font-weight: 600;
        padding: 0.12rem 0.45rem;
        border-radius: var(--radius-pill);
        background: color-mix(in srgb, var(--forest) 12%, #fff);
        color: var(--forest-deep);
        border: 1px solid color-mix(in srgb, var(--forest) 22%, transparent);
      }
    `,
  ],
})
export class WalkParticipantsComponent {
  private static readonly MAX_VISIBLE = 5;

  /** null/undefined = non autorisé à voir ; [] = aucun participant humain. */
  @Input() names: string[] | null | undefined;

  /** Chiens inscrits (avatars stickers). */
  @Input() dogs: WalkParticipantDogView[] | null | undefined;

  protected hasDogs(): boolean {
    return Array.isArray(this.dogs) && this.dogs.length > 0;
  }

  protected visibleDogs(): WalkParticipantDogView[] {
    return (this.dogs ?? []).slice(0, WalkParticipantsComponent.MAX_VISIBLE);
  }

  protected extraCount(): number {
    const n = this.dogs?.length ?? 0;
    return Math.max(0, n - WalkParticipantsComponent.MAX_VISIBLE);
  }

  protected avatarSrc(dog: WalkParticipantDogView): string {
    if (dog.avatarKey) {
      return dogAvatarSrc(dog.avatarKey);
    }
    if (dog.avatarUrl) {
      return dog.avatarUrl;
    }
    return dogAvatarSrc('01');
  }

  protected formatName(name: string): string {
    const trimmed = (name || '').trim();
    if (!trimmed) {
      return '—';
    }
    if (trimmed.startsWith('@') || /\s/.test(trimmed)) {
      return trimmed;
    }
    return `@${trimmed}`;
  }
}
