import { formatHeure } from './formatTime';

export const ENTRY_STATES = {
  DRAFT: { label: 'Brouillon', due: true },
  SUBMITTED: { label: 'À contrôler', due: true },
  VALIDATED: { label: 'Validé' },
  CANCELLED: { label: 'Annulé' },
};

const EMPTY_LINE = { categoryCode: 'FIRST', amount: '' };

/** Une messe (ou une recette sans messe) et les montants qu’on y a comptés. */
export function newGroup(event, parishName) {
  return {
    key: event?.id || crypto.randomUUID(),
    eventId: event?.id || null,
    time: event ? event.startsAt.slice(11, 16) : '',
    title: event?.title || '',
    place: event?.place || parishName || '',
    lines: [{ ...EMPTY_LINE, categoryCode: event ? 'FIRST' : 'OTHER' }],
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
  if (!group.time) return group.title || 'Autre recette';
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

/** Les recettes les plus courantes d’abord, « Autres recettes » en dernier. */
const USUAL = ['FIRST', 'CONSTRUCTION', 'CHAPEL', 'WEEKDAY', 'TITHE', 'ADORATION', 'FUNERAL'];
const rank = (code) => (code === 'OTHER' ? 99 : USUAL.includes(code) ? USUAL.indexOf(code) : 50);
export const sortCategories = (categories) => [...categories].sort((a, b) => rank(a.code) - rank(b.code) || a.label.localeCompare(b.label, 'fr'));

export const entryTitle = (entry) => (entry.reversalOf ? 'Correction d’un comptage' : entry.title);
