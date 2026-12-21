/** Libellés FR pour codes métier affichés à l’utilisateur (les codes API restent en anglais). */

export function walkTypeLabel(type: string | null | undefined): string {
  switch ((type || '').toUpperCase()) {
    case 'COMMUNITY':
      return 'Communautaire';
    case 'STAFF_GUIDED':
      return 'Encadrée (salarié)';
    case 'INDEP_GUIDED':
      return 'Encadrée (indépendant)';
    default:
      return type?.trim() || 'Balade';
  }
}

export function walkStatusLabel(status: string | null | undefined): string {
  switch ((status || '').toUpperCase()) {
    case 'DRAFT':
      return 'Brouillon';
    case 'PUBLISHED':
      return 'Publiée';
    case 'IN_PROGRESS':
      return 'En cours';
    case 'COMPLETED':
      return 'Terminée';
    case 'CANCELLED':
      return 'Annulée';
    default:
      return status?.trim() || '—';
  }
}

export function bookingStatusLabel(status: string | null | undefined): string {
  switch ((status || '').toUpperCase()) {
    case 'PENDING_PAYMENT':
      return 'Paiement en attente';
    case 'CONFIRMED':
      return 'Confirmée';
    case 'CANCELLED_FREE':
      return 'Annulée (gratuite)';
    case 'CANCELLED_LATE':
      return 'Annulée (tardive)';
    case 'COMPLETED':
      return 'Terminée';
    case 'NO_SHOW':
      return 'Absent';
    case 'WAITLISTED':
      return 'Liste d’attente';
    default:
      return status?.trim() || '—';
  }
}

export function waitlistStatusLabel(status: string | null | undefined): string {
  switch ((status || '').toUpperCase()) {
    case 'WAITING':
      return 'En attente';
    case 'OFFERED':
      return 'Place proposée';
    case 'ACCEPTED':
      return 'Acceptée';
    case 'EXPIRED':
      return 'Offre expirée';
    case 'CANCELLED':
      return 'Annulée';
    default:
      return status?.trim() || '—';
  }
}

export function dossierStatusLabel(status: string | null | undefined): string {
  switch ((status || '').toUpperCase()) {
    case 'DRAFT':
      return 'Brouillon';
    case 'PENDING':
      return 'En attente admin';
    case 'VALIDATED':
      return 'Validé';
    case 'REFUSED':
      return 'Refusé';
    case 'EXPIRED':
      return 'Expiré';
    default:
      return status?.trim() || '—';
  }
}

export function reviewStatusLabel(status: string | null | undefined): string {
  switch ((status || '').toUpperCase()) {
    case 'VALIDATED':
    case '':
      return 'Profil validé';
    case 'PENDING':
      return 'En attente admin';
    case 'REFUSED':
      return 'Profil refusé';
    case 'DRAFT':
      return 'Brouillon';
    default:
      return status?.trim() || 'Profil validé';
  }
}

export function roleLabel(role: string | null | undefined): string {
  switch ((role || '').toUpperCase()) {
    case 'USER':
      return 'Inscrit';
    case 'MEMBER':
      return 'Adhérent';
    case 'COMMUNITY_ORG':
      return 'Organisateur';
    case 'WALKER_STAFF':
      return 'Encadrant salarié';
    case 'WALKER_INDEP':
      return 'Encadrant indépendant';
    case 'ADMIN':
      return 'Admin';
    default:
      return role?.trim() || '—';
  }
}

const ROLE_PRIORITY = [
  'ADMIN',
  'WALKER_INDEP',
  'WALKER_STAFF',
  'COMMUNITY_ORG',
  'MEMBER',
  'USER',
] as const;

export type AppRole = (typeof ROLE_PRIORITY)[number];

/** Rôle le plus élevé du compte connecté. */
export function primaryRole(roles: string[] | null | undefined): AppRole {
  const set = new Set(
    (roles ?? []).map((role) => role.replace(/^ROLE_/i, '').toUpperCase()),
  );
  return ROLE_PRIORITY.find((role) => set.has(role)) ?? 'USER';
}

/** Pastille d’accueil : libellé selon le rôle principal. */
export function homeRoleBadge(roles: string[] | null | undefined): { role: AppRole; label: string } {
  const role = primaryRole(roles);
  if (role === 'MEMBER') {
    return { role, label: 'Adhérent · Club' };
  }
  return { role, label: roleLabel(role) };
}

export function sizeLabel(size: string | null | undefined): string {
  switch ((size || '').toUpperCase()) {
    case 'TINY':
      return 'Très petit';
    case 'SMALL':
      return 'Petit';
    case 'MEDIUM':
      return 'Moyen';
    case 'LARGE':
      return 'Grand';
    case 'GIANT':
      return 'Très grand';
    default:
      return size?.trim() || '—';
  }
}

export function energyLabel(level: string | null | undefined): string {
  switch ((level || '').toUpperCase()) {
    case 'VERY_LOW':
      return 'Très basse';
    case 'LOW':
      return 'Basse';
    case 'MEDIUM':
      return 'Moyenne';
    case 'HIGH':
      return 'Haute';
    case 'VERY_HIGH':
      return 'Très haute';
    default:
      return level?.trim() || '—';
  }
}

export function sociabilityLabel(level: string | null | undefined): string {
  switch ((level || '').toUpperCase()) {
    case 'EXCELLENT':
      return 'Excellente';
    case 'GOOD':
      return 'Bonne';
    case 'AVERAGE':
      return 'Moyenne';
    case 'FRAGILE':
      return 'Fragile';
    case 'UNKNOWN':
      return 'Inconnue';
    default:
      return level?.trim() || '—';
  }
}

export function conversationTypeLabel(type: string | null | undefined): string {
  switch ((type || '').toUpperCase()) {
    case 'WALK':
      return 'Balade';
    case 'DIRECT':
      return 'Privé';
    case 'SUPPORT':
      return 'Support';
    case 'MODERATION':
      return 'Modération';
    case 'DOG_REVIEW':
      return 'Dossier chien';
    default:
      return type?.trim() || 'Conversation';
  }
}

export function sexLabel(sex: string | null | undefined): string {
  switch ((sex || '').toUpperCase()) {
    case 'MALE':
      return 'Mâle';
    case 'FEMALE':
      return 'Femelle';
    default:
      return sex?.trim() || '—';
  }
}

export function sterilizedLabel(sterilized: boolean | null | undefined): string {
  return sterilized ? 'Oui' : 'Non';
}

export function dangerCategoryLabel(category: string | null | undefined): string {
  switch ((category || '').trim()) {
    case '1':
      return 'Catégorie 1';
    case '2':
      return 'Catégorie 2';
    default:
      return 'Aucune';
  }
}

export function traitLevelLabel(level: string | null | undefined): string {
  switch ((level || '').toUpperCase()) {
    case 'EXCELLENT':
      return 'Excellent';
    case 'GOOD':
      return 'Bon';
    case 'AVERAGE':
      return 'Moyen';
    case 'FRAGILE':
      return 'Fragile';
    case 'UNKNOWN':
      return 'Inconnu';
    case 'LOW':
      return 'Faible';
    case 'MEDIUM':
      return 'Moyen';
    case 'HIGH':
      return 'Élevé';
    case 'NONE':
      return 'Aucun';
    default:
      return level?.trim() || '—';
  }
}

export function docTypeLabel(docType: string | null | undefined): string {
  switch ((docType || '').toUpperCase()) {
    case 'VACCINATION':
    case 'VACCINE':
      return 'Vaccination';
    case 'INSURANCE':
      return 'Assurance responsabilité civile';
    case 'IDENTIFICATION':
      return 'Identification';
    case 'OTHER':
      return 'Autre';
    default:
      return docType?.trim() || 'Document';
  }
}

export function documentStatusLabel(status: string | null | undefined): string {
  switch ((status || '').toUpperCase()) {
    case 'PENDING':
      return 'En attente';
    case 'VALIDATED':
      return 'Validé';
    case 'REFUSED':
      return 'Refusé';
    case 'EXPIRED':
      return 'Expiré';
    default:
      return status?.trim() || '—';
  }
}
