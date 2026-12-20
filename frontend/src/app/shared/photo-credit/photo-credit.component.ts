import { ChangeDetectionStrategy, Component, Input } from '@angular/core';

@Component({
  selector: 'app-photo-credit',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (author || licenseShortName || sourceUrl) {
      <p class="photo-credit">
        Photo :
        @if (sourceUrl) {
          <a [href]="sourceUrl" target="_blank" rel="noopener noreferrer">{{ author || 'Auteur' }}</a>
        } @else {
          <span>{{ author || 'Auteur' }}</span>
        }
        ·
        @if (licenseUrl) {
          <a [href]="licenseUrl" target="_blank" rel="noopener noreferrer">{{
            licenseShortName || 'licence'
          }}</a>
        } @else {
          <span>{{ licenseShortName || 'licence' }}</span>
        }
        ·
        <a href="https://commons.wikimedia.org/" target="_blank" rel="noopener noreferrer"
          >Wikimedia Commons</a
        >
      </p>
    }
  `,
  styles: `
    .photo-credit {
      margin: 0.35rem 0 0;
      font-size: 0.72rem;
      color: var(--muted, #5c675c);
      line-height: 1.35;
    }
    .photo-credit a {
      color: inherit;
    }
  `,
})
export class PhotoCreditComponent {
  @Input() author?: string | null;
  @Input() licenseShortName?: string | null;
  @Input() licenseUrl?: string | null;
  @Input() sourceUrl?: string | null;
}
