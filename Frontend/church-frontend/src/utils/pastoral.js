export const GROUP_KINDS = {
  CPP: 'Conseil pastoral (CPP)', CPAE: 'Conseil économique (CPAE)', COMMISSION: 'Commission', ASSOCIATION: 'Association', CHOIR: 'Chorale', MOVEMENT: 'Mouvement', PRAYER_GROUP: 'Groupe de prière', FEDERATION: 'Fédération', OTHER: 'Autre groupe',
};
/** Rubriques de la liste des groupes, dans l’ordre d’affichage. */
export const GROUP_SECTIONS = [
  ['Conseils', ['CPP', 'CPAE']],
  ['Commissions', ['COMMISSION']],
  ['Chorales', ['CHOIR']],
  ['Mouvements et associations', ['MOVEMENT', 'ASSOCIATION', 'FEDERATION', 'OTHER', 'PRAYER_GROUP']],
];
/** Une paroisse n’a qu’un conseil de chaque sorte : son nom est connu d’avance. */
export const USUAL_NAMES = { CPP: 'Conseil pastoral paroissial', CPAE: 'Conseil paroissial pour les affaires économiques' };
export const USUAL_DUTIES = ['Président', 'Présidente', 'Vice-président', 'Vice-présidente', 'Secrétaire', 'Trésorier', 'Trésorière', 'Conseiller', 'Conseillère', 'Membre'];
export const PERSON_KINDS = { PERSON: 'Personne', PRIEST: 'Prêtre', GROUP: 'Groupe' };
export const ACTIVITY_STATES = { DRAFT: 'À confirmer', CONFIRMED: 'Confirmée', CANCELLED: 'Annulée' };
export const DAYS = { MONDAY: 'lundi', TUESDAY: 'mardi', WEDNESDAY: 'mercredi', THURSDAY: 'jeudi', FRIDAY: 'vendredi', SATURDAY: 'samedi', SUNDAY: 'dimanche' };
const CODES = Object.keys(DAYS);

/** Jour de la semaine d’une date, au format attendu par l’agenda pastoral. */
export const weekdayOf = (date) => (date ? CODES[(new Date(`${date}T12:00:00Z`).getUTCDay() + 6) % 7] : CODES[0]);

/** Répétitions possibles, dites avec la date choisie : « Chaque samedi ». */
export function repeatOptions(date, weekday) {
  const day = DAYS[weekday || weekdayOf(date)];
  return [
    { value: 'ONCE', label: 'Une seule fois' },
    { value: 'WEEKLY', label: `Chaque ${day}` },
    { value: 'FIRST_WEEKDAY', label: `Le premier ${day} du mois` },
    { value: 'SECOND_WEEKDAY', label: `Le deuxième ${day} du mois` },
    { value: 'THIRD_WEEKDAY', label: `Le troisième ${day} du mois` },
    { value: 'LAST_WEEKDAY', label: `Le dernier ${day} du mois` },
    { value: 'MONTHLY_DATE', label: date ? `Le ${Number(date.slice(8))} de chaque mois` : 'À la même date chaque mois' },
  ];
}

const contains = (year, date) => year.values.startsOn <= date && date <= year.values.endsOn;

/** Année de l’activité : celle déjà choisie si elle convient, sinon celle qui contient la date. */
export function yearFor(years, date, current) {
  return years.find((year) => year.id === current && contains(year, date)) || years.find((year) => contains(year, date)) || null;
}

/** De septembre à août, comme l’année pastorale habituelle. */
export function usualYear(today) {
  const first = Number(today.slice(0, 4)) - (today.slice(5, 7) < '09' ? 1 : 0);
  return { name: `${first}-${first + 1}`, startsOn: `${first}-09-01`, endsOn: `${first + 1}-08-31`, zone: 'Africa/Lome' };
}

export const sameName = (a, b) => a.trim().toLocaleLowerCase('fr') === b.trim().toLocaleLowerCase('fr');
export const isCurrent = (mandate, today) => !mandate.values.endsOn || mandate.values.endsOn >= today;

/** Fichier lisible par Excel. Une cellule qui ressemble à une formule est neutralisée. */
export function toCsv(rows) {
  const cell = (value) => `"${String(value ?? '').replace(/^\s*[=+@-]/, "'$&").replaceAll('"', '""')}"`;
  return ['\uFEFF', rows.map((row) => row.map(cell).join(';')).join('\r\n')];
}
