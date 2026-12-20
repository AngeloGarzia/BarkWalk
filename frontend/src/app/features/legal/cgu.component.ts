// Page publique : conditions générales d'utilisation.
import { Component, ChangeDetectionStrategy } from '@angular/core';
import { CGU_CONTENT } from './content/cgu.content';
import { LegalPageComponent } from './legal-page.component';

@Component({
  selector: 'app-cgu',
  standalone: true,
  imports: [LegalPageComponent],
  template: `<app-legal-page [document]="document" />`,
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class CguComponent {
  protected readonly document = CGU_CONTENT;
}
