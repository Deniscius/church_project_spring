import { addDays } from './celebrationSlots';
import { formatJour } from './formatDate';
import { formatHeure } from './formatTime';

/** Heure locale de la paroisse (Lomé vit à l’heure universelle), en millisecondes. */
const at = (local) => Date.parse(`${local.slice(0, 16)}:00Z`);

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

export const NEEDS = [
  { value: 'ALWAYS', label: 'À chaque messe' },
  { value: 'SUNDAY', label: 'Le dimanche et les jours de fête' },
  { value: 'OPTIONAL', label: 'Au besoin' },
  { value: 'HIDDEN', label: 'Jamais', hint: 'Ce service ne s’affiche plus dans les équipes.' },
];

/** Au-delà, une équipe incomplète est normale ; en deçà de SOON, une réponse qui manque devient un point à régler. */
const TEAM_DAYS = 14;
const SOON = 7;

/** Heure de la paroisse, comparable aux heures des célébrations. */
export const parishNow = () => new Date().toISOString().slice(0, 19);
export const begun = (event) => event.startsAt <= parishNow();
const daysBefore = (event) => (at(event.startsAt) - Date.now()) / 86_400_000;
const over = (event) => event.status === 'CANCELLED' || event.sourceState === 'REMOVED';

export function expected(role, event) {
  if (event.kind !== 'MASS') return false;
  if (role.need === 'ALWAYS') return true;
  const sunday = new Date(`${event.startsAt.slice(0, 10)}T12:00:00Z`).getUTCDay() === 0;
  return role.need === 'SUNDAY' && (sunday || event.special);
}

/**
 * Où en est chaque service d’une célébration.
 * state : ok, wait (réponse attendue), no (indisponible), none (personne), choir (psaume confié à la chorale).
 * due : il faut agir maintenant.
 */
export function teamLines(event, { roles, participants }) {
  const names = new Map(participants.map((person) => [person.id, person]));
  const lines = [];
  const upcoming = !over(event) && !begun(event);
  const team = (event.follow || []).filter((item) => !item.replaces);
  for (const role of sortRoles(roles)) {
    const people = team.filter((item) => item.roleCode === role.code);
    const needed = expected(role, event);
    for (const item of people) {
      const state = { CONFIRMED: 'ok', UNAVAILABLE: 'no' }[item.answer] || 'wait';
      lines.push({
        role, needed, item, state, person: names.get(item.participantId),
        due: upcoming && (state === 'no' || (state === 'wait' && daysBefore(event) <= SOON)),
      });
    }
    if (people.length || role.need === 'HIDDEN') continue;
    if (role.code === 'PSALM' && event.psalmSung && needed) lines.push({ role, needed, state: 'choir', due: false });
    else if (needed) lines.push({ role, needed, state: 'none', due: upcoming && daysBefore(event) <= TEAM_DAYS });
  }
  return lines;
}

export const pointsOf = (event, data) => teamLines(event, data).filter((line) => line.due).length;
export const pointsLabel = (count) => `${count} point${count > 1 ? 's' : ''} à régler`;

/** Réponse en toutes lettres, sans accorder avec une personne dont on ignore le genre. */
export function answerLabel(line) {
  if (line.state === 'ok') return 'A confirmé';
  if (line.state === 'no') return 'Indisponible';
  if (line.state === 'none') return 'À désigner';
  if (line.state === 'choir') return 'Chanté par la chorale';
  return line.due ? 'Sans réponse' : 'Réponse attendue';
}

export function eventState(event, data) {
  if (event.status === 'CANCELLED') return { label: 'Annulé' };
  if (event.sourceState === 'REMOVED') return { label: 'Messe retirée', due: true };
  if (begun(event)) {
    if (event.attendanceAt) return { label: 'Présences notées' };
    return { label: event.assignments.length ? 'Présences à noter' : '' };
  }
  const points = pointsOf(event, data);
  if (points) return { label: pointsLabel(points), due: true };
  if (event.sourceState === 'REVIEW') return { label: 'Équipe à vérifier', due: true };
  if (event.status === 'PUBLISHED') return { label: 'Équipe validée' };
  return { label: event.assignments.length ? 'À valider' : 'Équipe à former' };
}

const overlaps = (a, b) => a.startsAt < b.endsAt && a.endsAt > b.startsAt;

/** Pourquoi une personne ne peut pas servir à cette célébration ; vide si elle le peut. */
export function unavailable(personId, event, { absences, events, participants }) {
  const person = participants.find((item) => item.id === personId);
  if (person?.leftOn && person.leftOn < event.startsAt.slice(0, 10)) return 'aura quitté la paroisse';
  if (event.follow?.some((item) => item.participantId === personId && item.answer === 'UNAVAILABLE')) return 'indisponible';
  if (absences.some((absence) => absence.participantId === personId && overlaps(absence, event))) return 'absent';
  const other = events.find((item) => item.id !== event.id && item.status !== 'CANCELLED' && item.sourceState !== 'REMOVED'
    && overlaps(item, event) && item.assignments.some((link) => link.participantId === personId));
  return other ? `déjà pris à ${formatHeure(other.startsAt.slice(11, 16))}` : '';
}

/** Qui peut assurer ce service : les personnes libres d’abord, puis celles qui ont le moins servi. */
export function candidates(roleCode, event, data) {
  return data.participants
    .filter((person) => person.active && person.serviceCodes.includes(roleCode))
    .map((person) => ({ ...person, reason: unavailable(person.id, event, data) }))
    .sort((a, b) => Boolean(a.reason) - Boolean(b.reason) || (a.recentServices || 0) - (b.recentServices || 0) || a.name.localeCompare(b.name, 'fr'));
}

export const servedLabel = (count) => (count ? `${count} fois ces trois derniers mois` : 'n’a pas servi ces trois derniers mois');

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

export const minutesBetween = (start, end) => Math.round((at(end) - at(start)) / 60_000);
export const plusMinutes = (local, minutes) => new Date(at(local) + minutes * 60_000).toISOString().slice(0, 16);

export function durationLabel(minutes) {
  if (minutes % 1440 === 0) return `${minutes / 1440} jour${minutes > 1440 ? 's' : ''}`;
  if (minutes < 60) return `${minutes} min`;
  const rest = minutes % 60;
  return `${Math.floor(minutes / 60)} h${rest ? ` ${String(rest).padStart(2, '0')}` : ''}`;
}
