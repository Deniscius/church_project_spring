import { formatHeure } from './formatTime';

export const ENTRY_STATES = {
  DRAFT: { label: 'Brouillon', due: true },
  SUBMITTED: { label: 'À contrôler', due: true },
  VALIDATED: { label: 'Validé' },
  CANCELLED: { label: 'Annulé' },
};

/** Messes où une quête se fait d’habitude. */
export const MOMENTS = [
  { value: 'EVERY_MASS', label: 'À chaque messe' },
  { value: 'OTHER_DAYS', label: 'À chaque messe, sauf le premier dimanche du mois' },
  { value: 'SUNDAYS', label: 'Tous les dimanches' },
  { value: 'FIRST_SUNDAY', label: 'Le premier dimanche du mois' },
  { value: 'ON_DEMAND', label: 'Seulement quand je l’ajoute' },
];
export const momentLabel = (moment) => MOMENTS.find((item) => item.value === moment)?.label || '';

/** Les natifs des sept jours se règlent et s’ajoutent ensemble. */
export const isNative = (category) => category.code.startsWith('NATIVE_');
export const NATIVES_LABEL = 'Natifs, du lundi au dimanche';

/** Quêtes habituelles d’un jour (AAAA-MM-JJ), dans l’ordre de la paroisse. */
export function usualCategories(categories, day) {
  const sunday = new Date(`${day}T12:00:00Z`).getUTCDay() === 0;
  const first = sunday && Number(day.slice(8, 10)) <= 7;
  const fits = { EVERY_MASS: true, OTHER_DAYS: !first, SUNDAYS: sunday, FIRST_SUNDAY: first };
  return categories.filter((category) => category.active !== false && fits[category.moment]);
}

export const newCode = () => `C_${crypto.randomUUID().replaceAll('-', '').toUpperCase()}`;
const emptyLine = (category) => ({ categoryCode: category.code, amount: '' });

/** Une messe (ou une recette sans messe) et les montants qu’on y a comptés. */
/** planned : les quêtes habituelles du jour ; sinon une seule recette, à choisir. */
export function newGroup(event, parishName, categories, day, planned = Boolean(event)) {
  const active = categories.filter((category) => category.active !== false);
  const usual = usualCategories(categories, day);
  const single = active.find((category) => category.moment === 'ON_DEMAND') || usual[0] || active[0];
  const chosen = planned && usual.length ? usual : [single].filter(Boolean);
  return {
    key: event?.id || crypto.randomUUID(),
    eventId: event?.id || null,
    time: event ? event.startsAt.slice(11, 16) : '',
    title: event?.title || (planned ? 'Quêtes du jour' : ''),
    place: event?.place || parishName || '',
    lines: chosen.map(emptyLine),
  };
}

/** Lignes enregistrées, regroupées par messe. */
export function groupLines(lines, events = []) {
  const groups = new Map();
  for (const line of lines) {
    const time = line.celebrationTime?.slice(0, 5) || '';
    const key = `${line.eventId || ''}|${time}|${line.place}`;
    if (!groups.has(key)) {
      groups.set(key, {
        key, eventId: line.eventId, time, place: line.place, title: events.find((event) => event.id === line.eventId)?.title || '', lines: [],
      });
    }
    groups.get(key).lines.push({ categoryCode: line.categoryCode, amount: line.amount == null ? '' : String(line.amount) });
  }
  return [...groups.values()];
}

export function groupName(group) {
  if (!group.time) return group.title || (group.lines.length > 1 ? 'Quêtes du jour' : 'Autre recette');
  return [formatHeure(group.time), group.title].filter(Boolean).join(', ');
}

const amountOf = (line) => (line.amount === '' ? null : Number(line.amount));

export const toLines = (groups) => groups.flatMap((group) => group.lines.map((line) => ({
  categoryCode: line.categoryCode,
  amount: amountOf(line),
  eventId: group.eventId || null,
  celebrationTime: group.time || null,
  place: group.place.trim(),
})));

/** Somme des montants, ou null tant qu’il en manque un. */
export function totalOf(groups) {
  const amounts = groups.flatMap((group) => group.lines.map(amountOf));
  return amounts.length && amounts.every((amount) => amount != null) ? amounts.reduce((sum, amount) => sum + amount, 0) : null;
}

export const entryTitle = (entry) => (entry.reversalOf ? 'Correction d’un comptage' : entry.title);
