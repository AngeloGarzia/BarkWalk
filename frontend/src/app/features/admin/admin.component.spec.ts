import { describe, it, expect, beforeEach } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withXhr } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { AdminComponent } from './admin.component';

describe('AdminComponent', () => {
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AdminComponent],
      providers: [
        provideHttpClient(withXhr()),
        provideHttpClientTesting(),
        provideRouter([]),
      ],
    }).compileComponents();
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    // Absorber les requêtes du ngOnInit
    httpMock.match(() => true).forEach((r) => r.flush(null));
  });

  // Vérifie la création du tableau de bord admin.
  it('Se crée sans erreur.', () => {
    const fixture = TestBed.createComponent(AdminComponent);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('affiche le formulaire d’invitation.', () => {
    const fixture = TestBed.createComponent(AdminComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Inviter un membre');
    expect(fixture.nativeElement.textContent).toContain('Envoyer l’invitation');
  });

  it('affiche la tuile de recherche et de rôles.', () => {
    const fixture = TestBed.createComponent(AdminComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Rôles des comptes');
    expect(fixture.nativeElement.textContent).toContain('Rechercher un compte');
  });

  it('recherche un compte puis enregistre les rôles.', () => {
    const fixture = TestBed.createComponent(AdminComponent);
    const component = fixture.componentInstance;
    fixture.detectChanges();
    httpMock.match(() => true).forEach((r) => r.flush([]));

    component['userSearchForm'].setValue({ query: 'nina' });
    component['searchUsers']();
    const search = httpMock.expectOne((req) => req.url === '/api/admin/users' && req.params.get('q') === 'nina');
    search.flush([
      {
        id: 12,
        email: 'nina@example.com',
        firstName: 'Nina',
        lastName: 'Martin',
        roles: ['USER'],
      },
    ]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('nina@example.com');

    component['selectUser']({
      id: 12,
      email: 'nina@example.com',
      firstName: 'Nina',
      lastName: 'Martin',
      roles: ['USER'],
    });
    component['draftRoles'].set(['USER', 'WALKER_INDEP']);
    component['saveRoles']();
    const save = httpMock.expectOne('/api/admin/users/12/roles');
    expect(save.request.method).toBe('PUT');
    save.flush({
      id: 12,
      email: 'nina@example.com',
      firstName: 'Nina',
      lastName: 'Martin',
      roles: ['USER', 'WALKER_INDEP'],
    });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Rôles mis à jour pour nina@example.com.');
  });

  it('affiche la fiche chien en français, le maître et le bouton message.', () => {
    const fixture = TestBed.createComponent(AdminComponent);
    fixture.detectChanges();
    httpMock.match((req) => req.url !== '/api/admin/dogs/pending').forEach((r) => r.flush([]));
    const pending = httpMock.expectOne('/api/admin/dogs/pending');
    pending.flush([
      {
        id: 5,
        name: 'Donald',
        breed: 'Belgian Malinois',
        sex: 'MALE',
        sterilized: true,
        sizeCategory: 'MEDIUM',
        energyLevel: 'HIGH',
        sociabilityDogs: 'GOOD',
        sociabilityHumans: 'GOOD',
        identificationNumber: '184629374827',
        dossierStatus: 'PENDING',
        createdAt: '2026-12-01T10:00:00Z',
        ownerFirstName: 'Camille',
        ownerLastName: 'Durand',
        ownerRoles: ['MEMBER'],
        photos: [],
        documents: [],
      },
    ]);
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('Belgian Malinois');
    expect(text).toContain('Sociabilité chiens');
    expect(text).toContain('Bonne');
    expect(text).not.toContain('Soc. chiens GOOD');
    expect(text).toContain('Prénom : Camille');
    expect(text).toContain('Nom : Durand');
    expect(text).toContain('Rôle : Adhérent');
    expect(text).toContain('Envoyer un message au maître');
  });
});
