// Page publique : politique de confidentialité.
import { Component, ChangeDetectionStrategy } from '@angular/core';
import { CONFIDENTIALITE_CONTENT } from './content/confidentialite.content';
import { LegalPageComponent } from './legal-page.component';

@Component({
  selector: 'app-confidentialite',
  standalone: true,
  imports: [LegalPageComponent],
  template: `<app-legal-page [document]="document" />`,
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class ConfidentialiteComponent {
  protected readonly document = CONFIDENTIALITE_CONTENT;
}
