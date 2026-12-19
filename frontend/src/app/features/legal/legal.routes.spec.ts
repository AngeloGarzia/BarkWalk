import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, RouterOutlet } from '@angular/router';
import { beforeEach, describe, expect, it } from 'vitest';
import { routes } from '../../app.routes';
import { LEGAL_CONFIG, formatLegalLastUpdated } from './legal.config';

@Component({
  standalone: true,
  imports: [RouterOutlet],
  template: `<router-outlet />`,
})
class LegalRouteHost {}

describe('Pages légales', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [LegalRouteHost],
      providers: [provideRouter(routes)],
    }).compileComponents();
  });

  async function open(path: string): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(LegalRouteHost);
    const router = TestBed.inject(Router);
    await router.navigateByUrl(path);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('La route /legal/confidentialite rend son titre.', async () => {
    const el = await open('/legal/confidentialite');
    expect(el.querySelector('h1')?.textContent).toContain('Politique de confidentialité');
    expect(el.textContent).toContain(formatLegalLastUpdated(LEGAL_CONFIG.lastUpdated));
  });

  it('La route /legal/mentions-legales rend son titre.', async () => {
    const el = await open('/legal/mentions-legales');
    expect(el.querySelector('h1')?.textContent).toContain('Mentions légales');
  });

  it('La route /legal/cgu rend son titre.', async () => {
    const el = await open('/legal/cgu');
    expect(el.querySelector('h1')?.textContent).toContain('Conditions générales');
  });
});
