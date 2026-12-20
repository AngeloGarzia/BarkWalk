// Champ de recherche ville / code postal avec suggestions.
import {
  Component,
  Output,
  EventEmitter,
  Input,
  inject,
  signal,
  OnInit,
  OnDestroy,
  ChangeDetectionStrategy
} from '@angular/core';
import { ReactiveFormsModule, FormControl } from '@angular/forms';
import { Subscription } from 'rxjs';
import { debounceTime, distinctUntilChanged, switchMap, catchError, of } from 'rxjs';
import { CityService, City } from '../city.service';

@Component({
  selector: 'app-city-picker',
  standalone: true,
  imports: [ReactiveFormsModule],
  template: `
    <div class="city-picker">
      <input
        [formControl]="searchCtrl"
        type="text"
        placeholder="Ville ou code postal…"
        autocomplete="off"
        class="city-input"
        aria-label="Rechercher une ville ou un code postal"
      />
      @if (results().length > 0) {
        <ul class="city-dropdown" role="listbox">
          @for (city of results(); track city.id) {
            <li
              role="option"
              tabindex="0"
              (click)="select(city)"
              (keydown.enter)="select(city)"
            >
              {{ city.name }}
              <span class="postal">{{ city.postalCode }}</span>
            </li>
          }
        </ul>
      }
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.Eager,
  styles: [
    `
      .city-picker {
        position: relative;
      }
      .city-input {
        width: 100%;
        padding: 0.5rem 0.75rem;
        border: 1px solid var(--line);
        border-radius: 8px;
        font-size: 0.95rem;
        font-family: var(--font-body);
        background: white;
        outline: none;
        transition: border-color 0.15s;
      }
      .city-input:focus {
        border-color: var(--accent);
      }
      .city-dropdown {
        position: absolute;
        top: calc(100% + 4px);
        left: 0;
        right: 0;
        background: white;
        border: 1px solid var(--line);
        border-radius: 8px;
        list-style: none;
        margin: 0;
        padding: 4px 0;
        z-index: 100;
        box-shadow: 0 4px 16px rgba(0, 0, 0, 0.12);
      }
      .city-dropdown li {
        padding: 0.5rem 0.75rem;
        cursor: pointer;
        display: flex;
        justify-content: space-between;
        align-items: center;
        font-size: 0.95rem;
      }
      .city-dropdown li:hover,
      .city-dropdown li:focus {
        background: var(--bg);
        outline: none;
      }
      .postal {
        color: var(--muted);
        font-size: 0.82em;
      }
    `,
  ],
})
export class CityPickerComponent implements OnInit, OnDestroy {
  @Input() set initialCity(city: City | null | undefined) {
    if (city?.name) {
      this.hadSelection = true;
      this.searchCtrl.setValue(city.name, { emitEvent: false });
    } else {
      this.hadSelection = false;
      this.searchCtrl.setValue('', { emitEvent: false });
    }
  }

  @Output() citySelected = new EventEmitter<City | null>();

  private readonly cityService = inject(CityService);
  private sub?: Subscription;
  private hadSelection = false;

  protected readonly results = signal<City[]>([]);
  readonly searchCtrl = new FormControl('');

  ngOnInit(): void {
    this.sub = this.searchCtrl.valueChanges
      .pipe(
        debounceTime(280),
        distinctUntilChanged(),
        switchMap((q) => {
          const query = (q ?? '').trim();
          if (!query) {
            if (this.hadSelection) {
              this.hadSelection = false;
              this.citySelected.emit(null);
            }
            return of([]);
          }
          // CP : dès 2 chiffres ; nom de ville : dès 2 lettres.
          if (query.length < 2) {
            return of([]);
          }
          return this.cityService.search(query);
        }),
        catchError(() => of([])),
      )
      .subscribe((cities) => this.results.set(cities));
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  protected select(city: City): void {
    this.results.set([]);
    this.hadSelection = true;
    this.searchCtrl.setValue(city.name, { emitEvent: false });
    this.citySelected.emit(city);
  }
}
