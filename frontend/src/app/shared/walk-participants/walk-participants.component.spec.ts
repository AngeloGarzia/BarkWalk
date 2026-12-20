import { describe, it, expect, beforeEach } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { WalkParticipantsComponent } from './walk-participants.component';

describe('WalkParticipantsComponent', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [WalkParticipantsComponent],
    }).compileComponents();
  });

  it('Se crée sans erreur.', () => {
    const fixture = TestBed.createComponent(WalkParticipantsComponent);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it("N'affiche rien si names est null et dogs absent.", () => {
    const fixture = TestBed.createComponent(WalkParticipantsComponent);
    fixture.componentInstance.names = null;
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.participants')).toBeNull();
  });

  it('Affiche les avatars stickers quand dogs est fourni.', () => {
    const fixture = TestBed.createComponent(WalkParticipantsComponent);
    fixture.componentInstance.dogs = [
      { dogId: 1, name: 'Pixel', avatarKey: '05' },
      { dogId: 2, name: 'Nala', avatarKey: '03' },
    ];
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('.avatar').length).toBe(2);
    expect(fixture.nativeElement.textContent).toContain('2 chiens');
    const img = fixture.nativeElement.querySelector('img') as HTMLImageElement;
    expect(img.getAttribute('src')).toContain('/dog-avatars/05.svg');
  });
});
