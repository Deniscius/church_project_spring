const accepted = (row) => row.statut === 'APPROUVEE';

export const REGISTRATION_VIEWS = [
  { value: 'a-lire', label: 'À lire', match: (row) => row.statut === 'SOUMISE' },
  { value: 'a-ouvrir', label: 'Accès à ouvrir', match: (row) => accepted(row) && !row.paroisseActive },
  { value: 'en-service', label: 'En service', match: (row) => accepted(row) && row.paroisseActive === true },
  { value: 'refusees', label: 'Refusées', match: (row) => row.statut === 'REJETEE' },
  { value: 'toutes', label: 'Toutes', match: () => true },
];

/** Où en est le dossier, en quelques mots. due : il attend une réponse. */
export function registrationState(row) {
  if (row.statut === 'SOUMISE') return { label: 'À lire', due: true };
  if (row.statut === 'REJETEE') return { label: 'Refusée' };
  return row.paroisseActive ? { label: 'En service' } : { label: 'Accès à ouvrir', due: true };
}
