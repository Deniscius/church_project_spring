import { WEEK_DAYS, WEEK_DAY_LABELS } from '../constants/enums';

/** Semaine telle qu’on la lit : du lundi au dimanche. */
export const WEEK = [...WEEK_DAYS.slice(1), WEEK_DAYS[0]];
const name = (day) => WEEK_DAY_LABELS[day].toLocaleLowerCase('fr');
export const sortDays = (days) => WEEK.filter((day) => days.includes(day));

/** « tous les jours », « du lundi au samedi », « mardi, jeudi ». */
export function describeDays(days = []) {
  const sorted = sortDays(days);
  if (sorted.length === 7) return 'tous les jours';
  const first = WEEK.indexOf(sorted[0]);
  const inARow = sorted.length > 2 && sorted.every((day, index) => WEEK.indexOf(day) === first + index);
  return inARow ? `du ${name(sorted[0])} au ${name(sorted.at(-1))}` : sorted.map(name).join(', ');
}
