import { ROLES } from '../constants/roles';

/** title : fonction gardée dans la fiche d’accès à la paroisse. */
export const PARISH_JOBS = [
  { value: ROLES.SECRETAIRE, title: 'SECRETAIRE', label: 'Secrétaire', hint: 'Reçoit les demandes, encaisse, compte les quêtes.' },
  { value: ROLES.CURE, title: 'GESTIONNAIRE', label: 'Curé', hint: 'Accepte ou refuse les messes spéciales, contrôle les quêtes.' },
  { value: ROLES.COMPTABLE_LOCAL, title: 'CONSULTATION', label: 'Comptable', hint: 'Suit l’argent, demande les virements, contrôle et clôture les quêtes.' },
  { value: ROLES.ADMIN, title: 'ADMIN', label: 'Administrateur', hint: 'Règle l’équipe, les tarifs et le compte bancaire, et aide au secrétariat.' },
];

export const titleLabel = (title) => PARISH_JOBS.find((job) => job.title === title)?.label || 'Membre';

export const PLATFORM_JOBS = [
  { value: ROLES.COMPTABLE, label: 'Comptable de la plateforme', hint: 'Suit les inscriptions, les abonnements et les virements de toutes les paroisses.' },
  { value: ROLES.SUPER_ADMIN, label: 'Administrateur de la plateforme', hint: 'Gère les paroisses, les comptes et les réglages, et peut aider chaque paroisse.' },
];

export const isPlatformRole = (role) => PLATFORM_JOBS.some((job) => job.value === role);

const plain = (text) => text.trim().normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');
export const usualUsername = (form) => [plain(form.prenom).split('-')[0], plain(form.nom)].filter(Boolean).join('.');

export function randomPassword() {
  const letters = 'abcdefghjkmnpqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ23456789';
  const picks = crypto.getRandomValues(new Uint32Array(12));
  return [...picks].map((pick, index) => (index && index % 4 === 0 ? '-' : '') + letters[pick % letters.length]).join('');
}

export const personName = (person) => [person?.prenom, person?.nom].filter(Boolean).join(' ') || person?.username || '';
