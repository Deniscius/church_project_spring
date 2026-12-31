import { majuscule } from './formatDate';
import { DAYS } from './pastoral';
import { placeText, plural, timeOf } from './programs';

export const PATHS = [
  ['COMMUNION', 'Vers la première communion', 'Première communion'],
  ['CONFIRMATION', 'Vers la confirmation', 'Confirmation'],
  ['ADULT', 'Catéchumènes adultes', 'Adultes'],
];
export const SACRAMENTS = [['COMMUNION', 'Première communion'], ['CONFIRMATION', 'Confirmation'], ['BAPTISM', 'Baptême']];
export const SACRAMENT_NAMES = Object.fromEntries(SACRAMENTS);
export const BAPTISM = [{ value: 'YES', label: 'Oui' }, { value: 'NO', label: 'Non' }, { value: 'UNKNOWN', label: 'À vérifier' }];
/** À partir de trois absences de suite, on prend des nouvelles de la famille. */
export const WORRYING = 3;

export const yearName = (year) => `${year}-${year + 1}`;
export const stepName = (step) => (step === 1 ? '1re année' : `${step}e année`);
export const pathYears = (settings, path) => ({ COMMUNION: settings.communionYears, CONFIRMATION: settings.confirmationYears, ADULT: settings.adultYears })[path];
export const fullName = (person) => `${person.lastName} ${person.firstNames}`;

export function meetingText(group) {
  const when = group.weekday ? `${majuscule(DAYS[group.weekday])} ${timeOf(group.time)}` : 'Jour à fixer';
  return [when, group.place ? placeText(group.place) : ''].filter(Boolean).join(', ');
}

export const absenceText = ({ absentInRow, absences, sessions }) => {
  if (absentInRow >= WORRYING) return `Absent ${absentInRow} fois de suite`;
  return absences ? `${plural(absences, 'absence')} sur ${sessions}` : '';
};

/** Le parcours vu d’avance : années faites, en cours, puis celles qui viennent. */
export function journey(person, settings) {
  const current = person.steps[0];
  if (!current) return [];
  const years = (path) => Array.from({ length: pathYears(settings, path) }, (_, index) => ({ path, step: index + 1 }));
  const plan = current.path === 'ADULT' ? years('ADULT') : [...years('COMMUNION'), ...years('CONFIRMATION')];
  const at = plan.findIndex(({ path, step }) => path === current.path && step === current.step);
  return plan.map(({ path, step }, index) => {
    const known = person.steps.find((item) => item.path === path && item.step === step);
    const done = index < at || current.result === 'PASSED' && index === at;
    return {
      key: `${path}${step}`,
      label: path === 'COMMUNION' ? stepName(step) : path === 'CONFIRMATION' ? (settings.confirmationYears > 1 ? `Confirmation, ${stepName(step)}` : 'Confirmation') : settings.adultYears > 1 ? stepName(step) : 'Préparation',
      state: done ? 'done' : index === at ? 'now' : 'next',
      detail: done ? (known ? `Terminée en ${known.year + 1}` : 'Déjà faite') : index === at ? 'En cours' : 'Ensuite',
    };
  });
}
