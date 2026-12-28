import { addDays } from './celebrationSlots';
import { formatJour } from './formatDate';
import { formatHeure } from './formatTime';

export const KINDS = {
  MASS: 'Messe', ADORATION: 'Adoration', CONFESSION: 'Confessions', MEETING: 'Réunion', PASSION: 'Passion', OTHER: 'Autre office',
};
export const PEOPLE_KINDS = { PRIEST: 'Prêtre', PERSON: 'Personne', GROUP: 'Groupe' };
export const PRIEST_ONLY = ['CELEBRANT', 'CONCELEBRANT'];

/** Du célébrant aux groupes, puis les services ajoutés par la paroisse. */
const ROLE_ORDER = ['CELEBRANT', 'CONCELEBRANT', 'FIRST_READING', 'PSALM', 'SECOND_READING', 'CHOIR', 'SERVERS', 'FIDEI_CUSTOS', 'ASSOCIATION'];
const rank = (code) => (ROLE_ORDER.indexOf(code) + 1 || ROLE_ORDER.length + 1);
export const sortRoles = (roles) => [...(roles || [])].sort(
  (a, b) => rank(a.code) - rank(b.code) || a.label.localeCompare(b.label, 'fr'),
);

export function eventState(event) {
  if (event.status === 'CANCELLED') return { label: 'Annulé' };
  if (event.sourceState === 'REMOVED') return { label: 'Messe retirée', due: true };
  if (event.sourceState === 'REVIEW') return { label: 'À vérifier', due: true };
  if (event.status === 'PUBLISHED') return { label: 'Équipe publiée' };
  return event.assignments.length ? { label: 'Brouillon', due: true } : { label: 'Équipe à former', due: true };
}

const overlaps = (a, b) => a.startsAt < b.endsAt && a.endsAt > b.startsAt;

/** Pourquoi une personne ne peut pas servir à cette célébration ; vide si elle le peut. */
export function unavailable(personId, event, { absences, events }) {
  if (absences.some((absence) => absence.participantId === personId && overlaps(absence, event))) return 'absent';
  const other = events.find((item) => item.id !== event.id && item.status !== 'CANCELLED' && item.sourceState !== 'REMOVED'
    && overlaps(item, event) && item.assignments.some((link) => link.participantId === personId));
  return other ? `déjà pris à ${formatHeure(other.startsAt.slice(11, 16))}` : '';
}

/** Absence en journées entières, ou avec ses heures si elle est plus courte. */
export function absenceLabel({ startsAt, endsAt }) {
  const [firstDay, start] = [startsAt.slice(0, 10), startsAt.slice(11, 16)];
  const [endDay, end] = [endsAt.slice(0, 10), endsAt.slice(11, 16)];
  if (start === '00:00' && end === '00:00') {
    const lastDay = addDays(endDay, -1);
    return lastDay === firstDay ? `le ${formatJour(firstDay)}` : `du ${formatJour(firstDay)} au ${formatJour(lastDay)}`;
  }
  return firstDay === endDay
    ? `le ${formatJour(firstDay)}, de ${formatHeure(start)} à ${formatHeure(end)}`
    : `du ${formatJour(firstDay)} à ${formatHeure(start)} au ${formatJour(endDay)} à ${formatHeure(end)}`;
}

/** Dates locales de la paroisse (sans fuseau), en minutes. */
const at = (local) => Date.parse(`${local.slice(0, 16)}:00Z`);
export const minutesBetween = (start, end) => Math.round((at(end) - at(start)) / 60_000);
export const plusMinutes = (local, minutes) => new Date(at(local) + minutes * 60_000).toISOString().slice(0, 16);

export function durationLabel(minutes) {
  if (minutes % 1440 === 0) return `${minutes / 1440} jour${minutes > 1440 ? 's' : ''}`;
  if (minutes < 60) return `${minutes} min`;
  const rest = minutes % 60;
  return `${Math.floor(minutes / 60)} h${rest ? ` ${String(rest).padStart(2, '0')}` : ''}`;
}
