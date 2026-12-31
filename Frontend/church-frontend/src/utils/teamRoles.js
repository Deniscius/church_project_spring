import { ROLES } from '../constants/roles';

/** title : fonction gardée dans la fiche d’accès à la paroisse. */
export const PARISH_JOBS = [
  { value: ROLES.SECRETAIRE, title: 'SECRETAIRE', label: 'Secrétaire', hint: 'Enregistre les demandes, encaisse et compte les quêtes. Ce rôle est le seul à pouvoir encaisser.' },
  { value: ROLES.CURE, title: 'GESTIONNAIRE', label: 'Curé', hint: 'Accepte ou refuse les messes spéciales, contrôle les quêtes.' },
  { value: ROLES.VICAIRE, title: 'VICAIRE', label: 'Vicaire', hint: 'Collaborateur du curé. Il a les mêmes droits que lui.' },
  { value: ROLES.COMPTABLE_LOCAL, title: 'CONSULTATION', label: 'Comptable', hint: 'Reçoit l’argent du secrétariat, demande les virements, contrôle et clôture les quêtes.' },
  { value: ROLES.ADMIN, title: 'ADMIN', label: 'Administrateur', hint: 'Règle l’équipe, les tarifs et le compte bancaire. Consulte les demandes sans les traiter.' },
];

/** Proposé seulement aux paroisses où la catéchèse est ouverte. */
const CATECHIST_JOB = { value: ROLES.CATECHISTE, title: 'CATECHISTE', label: 'Catéchiste', hint: 'Fait l’appel et suit ses groupes. Ne voit ni les demandes ni l’argent.' };
const ALL_JOBS = [...PARISH_JOBS, CATECHIST_JOB];
export const parishJobs = (parish) => (parish?.catechism ? ALL_JOBS : PARISH_JOBS);
export const jobTitle = (role) => ALL_JOBS.find((job) => job.value === role)?.title;

export const titleLabel = (title) => ALL_JOBS.find((job) => job.title === title)?.label || 'Membre';

export const PLATFORM_JOBS = [
  { value: ROLES.COMPTABLE, label: 'Comptable de la plateforme', hint: 'Suit les inscriptions, les abonnements et les virements de toutes les paroisses.' },
  { value: ROLES.SUPER_ADMIN, label: 'Administrateur de la plateforme', hint: 'Gère les paroisses, les comptes et les réglages, et consulte les demandes sans les traiter.' },
];

export const isPlatformRole = (role) => PLATFORM_JOBS.some((job) => job.value === role);

const plain = (text) => text.trim().normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');
export const usualUsername = (form) => [plain(form.prenom).split('-')[0], plain(form.nom)].filter(Boolean).join('.');

export function randomPassword() {
  const letters = 'abcdefghjkmnpqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ23456789';
  // Un tirage qui avantagerait les premières lettres est refait.
  const limit = 256 - (256 % letters.length);
  let password = '';
  while (password.length < 12) {
    const [pick] = crypto.getRandomValues(new Uint8Array(1));
    if (pick < limit) password += letters[pick % letters.length];
  }
  return password.match(/.{4}/g).join('-');
}

export const personName = (person) => [person?.prenom, person?.nom].filter(Boolean).join(' ') || person?.username || '';
