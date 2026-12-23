// Types TypeScript alignés sur l'API chiens.
export interface DogPhoto {
  id: number;
  url: string;
  sortOrder: number;
}

export interface DogDocument {
  id: number;
  docType: string;
  signedUrl?: string | null;
  expiresAt?: string | null;
  status: string;
}

export interface Dog {
  id: number;
  name: string;
  breed: string;
  birthDate?: string | null;
  sex: string;
  sterilized: boolean;
  weightKg?: number | null;
  sizeCategory: string;
  identificationNumber?: string | null;
  energyLevel: string;
  sociabilityDogs: string;
  sociabilityHumans: string;
  recallLevel?: string | null;
  leashPulling?: string | null;
  attentionNotes?: string | null;
  dangerCategory?: string | null;
  dossierStatus: string;
  refusalReason?: string | null;
  /** Échéance pour fournir les justificatifs après une validation sous réserve. */
  documentsDueAt?: string | null;
  createdAt: string;
  photos?: DogPhoto[];
  /** Sticker prédéfini 01–20 (affiché sur les balades). */
  avatarKey?: string | null;
}

export interface DogRequest {
  name: string;
  breed: string;
  birthDate?: string | null;
  sex: string;
  sterilized: boolean;
  weightKg?: number | null;
  sizeCategory: string;
  identificationNumber?: string | null;
  energyLevel: string;
  sociabilityDogs: string;
  sociabilityHumans: string;
  recallLevel?: string | null;
  leashPulling?: string | null;
  attentionNotes?: string | null;
  dangerCategory?: string | null;
  avatarKey?: string | null;
}
