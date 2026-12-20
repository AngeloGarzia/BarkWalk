// Racine Angular : délègue le rendu à la coquille applicative.
import { Component, ChangeDetectionStrategy } from '@angular/core';
import { ShellComponent } from './layout/shell.component';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [ShellComponent],
  changeDetection: ChangeDetectionStrategy.Eager,
  template: `<app-shell />`,
})
export class App {}
