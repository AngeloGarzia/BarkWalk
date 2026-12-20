import { ChangeDetectionStrategy, Component, Input } from '@angular/core';

@Component({
  selector: 'app-brand-logo',
  standalone: true,
  template: `
    <span class="lockup" [class.stacked]="stacked" aria-hidden="true">
      <span class="words">
        <span class="line">BARK</span>
        <span class="line"><span class="amp">&amp;</span>WALK</span>
      </span>
      <svg class="mark" viewBox="0 0 48 48">
        <path
          d="M16 20 12 8l10 8 10-8-4 12c4 2 7 6 7 11 0 7-6 12-13 12S9 28 9 21c0-5 3-9 7-11Z"
          fill="currentColor"
        />
        <circle cx="18.5" cy="24" r="1.6" fill="#2d6133" />
        <circle cx="27.5" cy="24" r="1.6" fill="#2d6133" />
        <ellipse cx="23" cy="29.5" rx="3.2" ry="2.2" fill="#2d6133" />
        <path
          d="M34 18c6 1 9 5 9 9"
          fill="none"
          stroke="currentColor"
          stroke-width="2.2"
          stroke-linecap="round"
        />
      </svg>
    </span>
  `,
  changeDetection: ChangeDetectionStrategy.Eager,
  styles: [
    `
      :host {
        display: inline-flex;
        color: var(--logo-cream);
      }

      .lockup {
        display: inline-flex;
        align-items: center;
        gap: 0.4rem;
      }

      .words {
        display: flex;
        align-items: baseline;
        gap: 0.28rem;
        font-family: var(--font-display);
        font-weight: 800;
        letter-spacing: 0.04em;
        line-height: 0.92;
      }

      .line {
        display: inline;
      }

      .amp {
        color: var(--logo-amp);
      }

      .mark {
        width: 1.7rem;
        height: 1.7rem;
        flex-shrink: 0;
      }

      .stacked .words {
        flex-direction: column;
        align-items: flex-start;
        gap: 0.02rem;
        font-size: 1.35rem;
      }

      .stacked .line {
        display: block;
      }

      .stacked .mark {
        width: 2.55rem;
        height: 2.55rem;
      }

      :host:not(.stacked-host) .words {
        font-size: 1.02rem;
      }
    `,
  ],
  host: {
    '[class.stacked-host]': 'stacked',
  },
})
export class BrandLogoComponent {
  @Input() stacked = false;
}
