/** Genres de messe : une demande a au plus un tarif pour chacun. */
export const NATURES = [
  { value: 'NORMALE', label: 'Messe de semaine' },
  { value: 'DOMINICALE', label: 'Messe du dimanche' },
  { value: 'SPECIALE', label: 'Messe spéciale', hint: 'La paroisse accepte ou refuse avant le paiement.' },
];

/** Genres encore sans tarif. except : tarif en cours de modification. */
export const freeNatures = (tariffs, except) => NATURES.filter((nature) => !tariffs.some((tariff) => tariff.publicId !== except && tariff.natureForfait === nature.value));

export const DELAYS = [
  { value: 0, label: 'Jusqu’à l’heure de la messe' },
  { value: 24, label: 'Un jour avant' },
  { value: 48, label: 'Deux jours avant' },
  { value: 72, label: 'Trois jours avant' },
  { value: 168, label: 'Une semaine avant' },
];

const spell = (hours) => (hours % 24 ? `${hours} heures avant` : `${hours / 24} jours avant`);

/** Choix proposés, avec le délai déjà enregistré s’il est différent. */
export function delayOptions(hours) {
  if (DELAYS.some((delay) => delay.value === hours)) return DELAYS;
  return [...DELAYS, { value: hours, label: spell(hours) }].sort((a, b) => a.value - b.value);
}

export function describeDelay(hours) {
  if (!hours) return 'À demander avant l’heure de la messe';
  const known = DELAYS.find((delay) => delay.value === hours);
  return `À demander au moins ${known ? known.label.replace(/^./, (letter) => letter.toLocaleLowerCase('fr')) : spell(hours)}`;
}
