// Page publique : mentions légales.
import { Component } from '@angular/core';
import { MENTIONS_LEGALES_CONTENT } from './content/mentions-legales.content';
import { LegalPageComponent } from './legal-page.component';

@Component({
  selector: 'app-mentions-legales',
  standalone: true,
  imports: [LegalPageComponent],
  template: `<app-legal-page [document]="document" />`,
})
export class MentionsLegalesComponent {
  protected readonly document = MENTIONS_LEGALES_CONTENT;
}
