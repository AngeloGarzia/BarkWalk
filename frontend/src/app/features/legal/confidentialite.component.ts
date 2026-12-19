// Page publique : politique de confidentialité.
import { Component } from '@angular/core';
import { CONFIDENTIALITE_CONTENT } from './content/confidentialite.content';
import { LegalPageComponent } from './legal-page.component';

@Component({
  selector: 'app-confidentialite',
  standalone: true,
  imports: [LegalPageComponent],
  template: `<app-legal-page [document]="document" />`,
})
export class ConfidentialiteComponent {
  protected readonly document = CONFIDENTIALITE_CONTENT;
}
