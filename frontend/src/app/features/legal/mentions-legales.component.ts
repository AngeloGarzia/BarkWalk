// Page publique : mentions légales.
import { Component, ChangeDetectionStrategy } from '@angular/core';
import { MENTIONS_LEGALES_CONTENT } from './content/mentions-legales.content';
import { LegalPageComponent } from './legal-page.component';

@Component({
  selector: 'app-mentions-legales',
  standalone: true,
  imports: [LegalPageComponent],
  template: `<app-legal-page [document]="document" />`,
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class MentionsLegalesComponent {
  protected readonly document = MENTIONS_LEGALES_CONTENT;
}
