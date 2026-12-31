import { addDays } from './celebrationSlots';
import { formatDate, formatJour, formatPart, majuscule } from './formatDate';
import { formatHeure } from './formatTime';
import { DAYS } from './pastoral';

/** Types proposés à la création d’un groupe, du plus courant au plus rare. */
export const GROUP_TYPES = [
  ['ASSOCIATION', 'Association'], ['MOVEMENT', 'Mouvement'], ['PRAYER_GROUP', 'Groupe de prière'], ['CHOIR', 'Chorale'],
  ['COMMISSION', 'Commission'], ['CPP', 'Conseil pastoral'], ['CPAE', 'Conseil économique'], ['OTHER', 'Autre'],
];
export const KIND_NAMES = { ...Object.fromEntries(GROUP_TYPES), CPP: 'Conseil', CPAE: 'Conseil', FEDERATION: 'Fédération', OTHER: 'Groupe' };
export const WHOLE_PARISH = 'paroisse';
export const UNKNOWN_PLACE = 'À préciser';

export const RANKS = [['FIRST_WEEKDAY', 'Premier'], ['SECOND_WEEKDAY', 'Deuxième'], ['THIRD_WEEKDAY', 'Troisième'], ['LAST_WEEKDAY', 'Dernier']];
const RANK_NAMES = Object.fromEntries(RANKS);
const USUAL = /^(chapelle|église|salle|grotte|foyer|presbytère|cour|ailleurs|à préciser)/i;

export const plural = (count, one, many = `${one}s`) => `${count} ${count > 1 ? many : one}`;
const lower = (text) => text.charAt(0).toLocaleLowerCase('fr') + text.slice(1);
export const placeText = (place) => (USUAL.test(place) ? lower(place) : place);
export const timeOf = (value) => (value ? formatHeure(value.slice(0, 5)) : '');

/** « Tous les jeudis », « Samedi 13 février ». */
export function whenText(line) {
  const day = DAYS[line.weekday];
  if (line.frequency === 'WEEKLY') return `Tous les ${day}s`;
  if (RANK_NAMES[line.frequency]) return `${RANK_NAMES[line.frequency]} ${day} du mois`;
  if (line.frequency === 'MONTHLY_DATE') return `Le ${Number(line.startsOn.slice(8))} de chaque mois`;
  if (!line.startsOn) return 'Date à fixer';
  return line.endsOn && line.endsOn !== line.startsOn ? `Du ${formatJour(line.startsOn)} au ${formatJour(line.endsOn)}` : majuscule(formatJour(line.startsOn));
}

export const lineText = (line) => [whenText(line), timeOf(line.time), line.place === UNKNOWN_PLACE ? 'lieu à préciser' : placeText(line.place)].filter(Boolean).join(', ');

/** « Le conseil pastoral y est déjà samedi 13 février à 9 h. » */
export function conflictText({ with: who, date, time, others }) {
  const more = others ? `, et ${plural(others, 'autre jour', 'autres jours')}` : '';
  return `${majuscule(who)} : lieu déjà pris ${formatJour(date)} à ${timeOf(time)}${more}.`;
}

export const waits = (line) => line.state === 'DRAFT' && Boolean(line.startsOn) && !line.note;

/** Lignes d’un programme, rangées par ce qu’il reste à faire. */
export function sortLines(lines) {
  const pending = lines.filter(waits);
  return {
    conflicts: pending.filter((line) => line.conflict),
    ready: pending.filter((line) => !line.conflict),
    returned: lines.filter((line) => line.note),
    undated: lines.filter((line) => line.state === 'DRAFT' && !line.startsOn && !line.note),
    confirmed: lines.filter((line) => line.state === 'CONFIRMED'),
  };
}

/** Contenu envoyé pour une ligne déjà connue, avec ce qui change. */
export const asInput = (line, change = {}) => ({
  title: line.title, frequency: line.frequency, startsOn: line.startsOn, endsOn: line.endsOn, weekday: line.weekday,
  time: line.time, durationMinutes: line.durationMinutes, place: line.place, version: line.version || 0, ...change,
});

/** L’année civile à venir, ou celle en cours pendant ses neuf premiers mois. */
export function nextProgramYear(today) {
  const year = Number(today.slice(0, 4)) + (today.slice(5, 7) > '09' ? 1 : 0);
  return { name: String(year), startsOn: `${year}-01-01`, endsOn: `${year}-12-31`, dueOn: `${year}-01-31`, version: 0 };
}

export const mondayOf = (date) => addDays(date, -((new Date(`${date}T12:00:00Z`).getUTCDay() + 6) % 7));

/** « Du 11 au 17 janvier 2027 », « Du 28 décembre 2026 au 3 janvier 2027 ». */
export function weekText(monday) {
  const sunday = addDays(monday, 6);
  const [from, to] = [formatDate(monday), formatDate(sunday)];
  if (monday.slice(0, 7) === sunday.slice(0, 7)) return `Du ${from.split(' ')[0]} au ${to}`;
  if (monday.slice(0, 4) === sunday.slice(0, 4)) return `Du ${from.split(' ').slice(0, 2).join(' ')} au ${to}`;
  return `Du ${from} au ${to}`;
}

const quarterStart = (date) => `${date.slice(0, 4)}-${String(Math.floor((Number(date.slice(5, 7)) - 1) / 3) * 3 + 1).padStart(2, '0')}-01`;
const quarterEnd = (start) => addDays(quarterStart(addDays(start, 100)), -1);

export function reportPeriods(today, year) {
  const current = quarterStart(today);
  const previous = quarterStart(addDays(current, -1));
  return [
    { value: 'courant', label: 'Ce trimestre', from: current, to: quarterEnd(current) },
    { value: 'dernier', label: 'Trimestre dernier', from: previous, to: quarterEnd(previous) },
    ...(year ? [{ value: 'annee', label: 'Toute l’année', from: year.startsOn, to: year.endsOn }] : []),
  ];
}

export const periodText = ({ from, to }) => {
  const month = (date, year) => formatPart(date, { month: 'long', ...(year ? { year: 'numeric' } : {}) });
  return majuscule(`${month(from, from.slice(0, 4) !== to.slice(0, 4))} à ${month(to, true)}`);
};

export const leaderAddress = (token) => `${window.location.origin}/programme#${token}`;

export function reminderText({ leader, group, parish, year, address }) {
  return [
    `Bonjour${leader ? ` ${leader}` : ''},`,
    `${parish} : nous attendons le programme ${year.name} de votre groupe « ${group} »${year.dueOn ? ` avant le ${formatDate(year.dueOn)}` : ''}.`,
    `Voici votre page pour le remplir, sans mot de passe : ${address}`,
    'Ce lien est réservé à votre groupe. Merci.',
  ].join('\n');
}
