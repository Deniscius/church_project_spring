import { addDays } from './celebrationSlots';
import { formatDate, formatJour, formatPart } from './formatDate';
import { formatHeure } from './formatTime';
import { parishTodayIso } from './parishCalendar';

export const DUTIES = { CURE: 'Curé', VICAIRE: 'Vicaire', PRETRE: 'Prêtre', DIACRE: 'Diacre', SEMINARISTE: 'Séminariste en stage' };
export const FORMER = { CURE: 'Ancien curé', VICAIRE: 'Ancien vicaire', PRETRE: 'Prêtre', DIACRE: 'Diacre', SEMINARISTE: 'Séminariste' };

export const hasLeft = (member) => Boolean(member.endedOn) && member.endedOn < parishTodayIso();
const monthOf = (iso) => formatPart(iso, { month: 'long', year: 'numeric' });

/** Depuis quand, jusqu’à quand. */
export function serviceText({ startedOn, endedOn }) {
  if (startedOn > parishTodayIso()) return `À partir du ${formatDate(startedOn)}`;
  if (endedOn) return `Jusqu’au ${formatDate(endedOn)}`;
  return startedOn ? `Depuis ${monthOf(startedOn)}` : '';
}

export function formerText({ startedOn, endedOn }) {
  const [from, to] = [startedOn?.slice(0, 4), endedOn.slice(0, 4)];
  return !from || from === to ? to : `${from} à ${to}`;
}

/** « Célèbre dimanche à 7 h et 10 h » : le prochain jour où il célèbre. */
export function nextMassesText(masses) {
  if (!masses?.length) return '';
  const day = masses[0].slice(0, 10);
  const hours = masses.filter((mass) => mass.startsWith(day)).map((mass) => formatHeure(mass.slice(11, 16)));
  const when = day === parishTodayIso() ? 'aujourd’hui' : formatJour(day);
  return `Célèbre ${when} à ${hours.length > 1 ? `${hours.slice(0, -1).join(', ')} et ${hours.at(-1)}` : hours[0]}`;
}

/** Fin d’absence, en dernier jour compris. */
export const absentText = (until) => {
  const midnight = until.slice(11, 16) === '00:00';
  return `Absent jusqu’au ${formatJour(midnight ? addDays(until.slice(0, 10), -1) : until)}`;
};

export const massesToGive = (count) => (count > 1 ? `${count} messes sont à confier à un autre prêtre` : 'Une messe est à confier à un autre prêtre');
