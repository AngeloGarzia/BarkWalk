// Mise en page commune des pages légales publiques.
import { Component, computed, input, ChangeDetectionStrategy } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LegalDocument } from './content/legal-document';
import { fillLegalPlaceholders, formatLegalLastUpdated, LEGAL_CONFIG } from './legal.config';

@Component({
  selector: 'app-legal-page',
  standalone: true,
  imports: [RouterLink],
  template: `
    <article class="legal-page">
      <p class="legal-nav">
        <a routerLink="/legal/confidentialite">Confidentialité</a>
        <a routerLink="/legal/mentions-legales">Mentions légales</a>
        <a routerLink="/legal/cgu">CGU</a>
      </p>
      <h1>{{ title() }}</h1>
      <p class="updated">Dernière mise à jour : {{ lastUpdated }}</p>
      @if (intro()) {
        <p class="intro">{{ intro() }}</p>
      }
      @for (section of sections(); track section.heading) {
        <section>
          <h2>{{ section.heading }}</h2>
          @for (paragraph of section.paragraphs ?? []; track paragraph) {
            <p>{{ paragraph }}</p>
          }
          @if (section.items?.length) {
            <ul>
              @for (item of section.items; track item) {
                <li>{{ item }}</li>
              }
            </ul>
          }
        </section>
      }
    </article>
  `,
  changeDetection: ChangeDetectionStrategy.Eager,
  styles: [
    `
      .legal-page {
        max-width: 42rem;
        margin: 0 auto;
        padding: 1.1rem 1rem 2rem;
        color: var(--ink);
        line-height: 1.55;
      }
      .legal-nav {
        display: flex;
        flex-wrap: wrap;
        gap: 0.65rem 1rem;
        margin: 0 0 1rem;
        font-size: 0.82rem;
      }
      .legal-nav a {
        color: var(--forest);
        font-weight: 700;
      }
      h1 {
        margin: 0 0 0.35rem;
        font-family: var(--font-display);
        font-size: 1.45rem;
        color: var(--forest-deep);
      }
      .updated {
        margin: 0 0 1rem;
        font-size: 0.82rem;
        color: var(--muted);
      }
      .intro,
      p {
        margin: 0 0 0.75rem;
      }
      h2 {
        margin: 1.25rem 0 0.45rem;
        font-size: 1.05rem;
        font-family: var(--font-display);
        color: var(--forest-deep);
      }
      ul {
        margin: 0 0 0.85rem;
        padding-left: 1.15rem;
      }
      li {
        margin-bottom: 0.4rem;
      }
      @media (min-width: 720px) {
        .legal-page {
          padding: 1.6rem 1.25rem 2.5rem;
        }
        h1 {
          font-size: 1.7rem;
        }
      }
    `,
  ],
})
export class LegalPageComponent {
  readonly document = input.required<LegalDocument>();
  protected readonly lastUpdated = formatLegalLastUpdated(LEGAL_CONFIG.lastUpdated);
  protected readonly title = computed(() => fillLegalPlaceholders(this.document().title));
  protected readonly intro = computed(() => {
    const intro = this.document().intro;
    return intro ? fillLegalPlaceholders(intro) : '';
  });
  protected readonly sections = computed(() =>
    this.document().sections.map((section) => ({
      heading: fillLegalPlaceholders(section.heading),
      paragraphs: (section.paragraphs ?? []).map(fillLegalPlaceholders),
      items: (section.items ?? []).map(fillLegalPlaceholders),
    })),
  );
}
