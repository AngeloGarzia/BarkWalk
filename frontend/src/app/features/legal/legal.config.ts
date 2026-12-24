// Identité de l'éditeur et date des textes légaux. Remplacer chaque valeur [ENTRE_CROCHETS] avant mise en ligne.
export const LEGAL_CONFIG = {
  lastUpdated: '2026-12-23',
  RAISON_SOCIALE: '[RAISON_SOCIALE]',
  FORME_JURIDIQUE: '[FORME_JURIDIQUE]',
  CAPITAL: '[CAPITAL]',
  ADRESSE: '[ADRESSE]',
  RCS: '[RCS]',
  SIRET: '[SIRET]',
  DIRECTEUR_PUBLICATION: '[DIRECTEUR_PUBLICATION]',
  EMAIL_RGPD: '[EMAIL_RGPD]',
  EMAIL_CONTACT: '[EMAIL_CONTACT]',
  TELEPHONE: '[TELEPHONE]',
  DOMAINE: '[DOMAINE]',
  FOURNISSEUR_CARTES: '[FOURNISSEUR_CARTES]',
  HEBERGEUR: 'OVH SAS',
  HEBERGEUR_ADRESSE: '2 rue Kellermann, 59100 Roubaix, France',
} as const;

export type LegalPlaceholderKey = keyof typeof LEGAL_CONFIG;

/** Remplace les jetons du type [RAISON_SOCIALE] par les valeurs de LEGAL_CONFIG. */
export function fillLegalPlaceholders(text: string): string {
  return text.replace(/\[([A-Z0-9_]+)\]/g, (token, key: string) => {
    if (key in LEGAL_CONFIG) {
      return String(LEGAL_CONFIG[key as LegalPlaceholderKey]);
    }
    return token;
  });
}

/** Date de dernière mise à jour, affichée en français. */
export function formatLegalLastUpdated(isoDate: string = LEGAL_CONFIG.lastUpdated): string {
  const [year, month, day] = isoDate.split('-').map(Number);
  if (!year || !month || !day) {
    return isoDate;
  }
  return new Date(Date.UTC(year, month - 1, day)).toLocaleDateString('fr-FR', {
    day: 'numeric',
    month: 'long',
    year: 'numeric',
    timeZone: 'UTC',
  });
}
