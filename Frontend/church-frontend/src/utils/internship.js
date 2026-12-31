import { ROLES } from '../constants/roles';
import { formatDate } from './formatDate';
import { parishTodayIso } from './parishCalendar';

export const internshipOver = (person) => Boolean(person?.stageFin) && person.stageFin < parishTodayIso();

/** Jours restants, 0 le dernier jour ; null sans stage en cours. */
export function internshipDaysLeft(person) {
  if (!person?.stageFin || internshipOver(person)) return null;
  return Math.round((Date.parse(person.stageFin) - Date.parse(parishTodayIso())) / 86_400_000);
}

const PRIESTS = [ROLES.CURE, ROLES.VICAIRE];

/** Un prêtre nommé ailleurs garde aussi un dernier jour : ce n’est pas un stage. */
export function internshipText(person) {
  if (!person?.stageFin) return '';
  const over = internshipOver(person);
  const label = PRIESTS.includes(person.role) ? (over ? 'A quitté la paroisse le' : 'Dans la paroisse jusqu’au') : (over ? 'Stage terminé le' : 'Stagiaire jusqu’au');
  return `${label} ${formatDate(person.stageFin)}`;
}

/** Peut vraiment se connecter aujourd’hui. */
export const isWorking = (person) => person.isActive !== false && !internshipOver(person);

const NEEDED = [
  [[ROLES.SECRETAIRE], 'Sans secrétaire, personne ne peut enregistrer une demande au guichet ni encaisser des espèces.'],
  [PRIESTS, 'Sans curé ni vicaire, personne ne peut accepter les messes spéciales.'],
  [[ROLES.COMPTABLE_LOCAL], 'Sans comptable, personne ne peut confirmer l’argent remis par le secrétariat ni demander un virement.'],
];

/** Ce qui est bloqué tant qu’un rôle n’a aucun compte en service. */
export const missingRoles = (members) => NEEDED.filter(([roles]) => !members.some((member) => roles.includes(member.role) && isWorking(member))).map(([, text]) => text);
