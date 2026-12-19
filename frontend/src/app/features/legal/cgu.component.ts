// Page publique : conditions générales d'utilisation.
import { Component } from '@angular/core';
import { CGU_CONTENT } from './content/cgu.content';
import { LegalPageComponent } from './legal-page.component';

@Component({
  selector: 'app-cgu',
  standalone: true,
  imports: [LegalPageComponent],
  template: `<app-legal-page [document]="document" />`,
})
export class CguComponent {
  protected readonly document = CGU_CONTENT;
}
