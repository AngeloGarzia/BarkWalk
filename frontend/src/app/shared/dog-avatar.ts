/** Stickers chiens prédéfinis (01–20) — races distinctes, assets dans /dog-avatars. */
export const DOG_AVATAR_KEYS = [
  '01',
  '02',
  '03',
  '04',
  '05',
  '06',
  '07',
  '08',
  '09',
  '10',
  '11',
  '12',
  '13',
  '14',
  '15',
  '16',
  '17',
  '18',
  '19',
  '20',
] as const;

export type DogAvatarKey = (typeof DOG_AVATAR_KEYS)[number];

/** Libellés d’inspiration race (choix UI). */
export const DOG_AVATAR_LABELS: Record<DogAvatarKey, string> = {
  '01': 'Husky',
  '02': 'Maltais',
  '03': 'Golden',
  '04': 'Labrador',
  '05': 'Shiba',
  '06': 'Berger',
  '07': 'Bouledogue',
  '08': 'Caniche',
  '09': 'Dalmatien',
  '10': 'Teckel',
  '11': 'Beagle',
  '12': 'Rottweiler',
  '13': 'Chihuahua',
  '14': 'Border',
  '15': 'Corgi',
  '16': 'Doberman',
  '17': 'Samoyède',
  '18': 'Boxer',
  '19': 'Yorkshire',
  '20': 'Carlin',
};

export function normalizeDogAvatarKey(raw: string | null | undefined): DogAvatarKey {
  const key = (raw ?? '').trim();
  if ((DOG_AVATAR_KEYS as readonly string[]).includes(key)) {
    return key as DogAvatarKey;
  }
  return '01';
}

export function dogAvatarSrc(raw: string | null | undefined): string {
  return `/dog-avatars/${normalizeDogAvatarKey(raw)}.svg`;
}

export function dogAvatarLabel(raw: string | null | undefined): string {
  return DOG_AVATAR_LABELS[normalizeDogAvatarKey(raw)];
}
