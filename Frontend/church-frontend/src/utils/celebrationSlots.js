/**
 * Messes réellement proposables pour une demande.
 * Chaque créneau rendu ici respecte déjà les règles du serveur : délai minimum,
 * jours autorisés, messe unique et honoraire publié sur le créneau.
 */
import {
  getForfaitDureeLabel,
  isMultiCelebrationForfait,
  NATURE_FORFAIT_LABELS,
} from '../constants/enums';
import { compareTimeAsc, formatTime } from './formatTime';
import {
  computeCelebrationDates,
  getDayEnumFromDateString,
  getMinimumCelebrationDateIso,
  isMesseUniqueDay,
  resolveAllowedDays,
  resolveHorairesForDate,
} from './schedulingUtils';

const HOUR = 3_600_000;

const isUnique = (forfait) => !isMultiCelebrationForfait(forfait?.nombreCelebration);

export function addDays(iso, days) {
  const date = new Date(`${iso}T12:00:00Z`);
  date.setUTCDate(date.getUTCDate() + days);
  return date.toISOString().slice(0, 10);
}

/** Lomé est à UTC+0 toute l’année. */
export function respectsDelay(iso, heure, delaiHeures) {
  const at = Date.parse(`${iso}T${formatTime(heure)}:00Z`);
  return Number.isFinite(at) && at >= Date.now() + (Number(delaiHeures) || 24) * HOUR;
}

/** Tarif applicable à un créneau, ou null si ce créneau ne peut pas être demandé. */
export function forfaitForSlot({ forfaits, type, slot, iso, speciale }) {
  const day = getDayEnumFromDateString(iso);
  const singles = (forfaits || []).filter(isUnique);
  const datePrecise = slot?.dateSpecifique === iso;
  const allowed = (forfait) => datePrecise
    || resolveAllowedDays(type?.joursCelebrationAutorises, forfait.joursCelebrationAutorises).includes(day);
  const byNature = (nature) => singles.find((f) => f.natureForfait === nature && allowed(f));

  if (slot?.natureHonoraire) return byNature(slot.natureHonoraire) || null;
  if (speciale) return byNature('SPECIALE') || null;
  const [first, second] = day === 'DIMANCHE' ? ['DOMINICALE', 'NORMALE'] : ['NORMALE', 'DOMINICALE'];
  return byNature(first) || byNature(second) || null;
}

/** Tarif d’une heure proposée par la personne, ou null si la paroisse ne l’accepte pas ce jour-là. */
export function customForfait({ iso, horaires, ...rest }) {
  if (isMesseUniqueDay(horaires, iso)) return null;
  const forfait = forfaitForSlot({ iso, ...rest });
  return forfait?.heurePersonnalise ? forfait : null;
}

/** Créneaux d’un jour, avec leur tarif. */
export function slotsForDate({ iso, horaires, forfaits, type, speciale }) {
  return resolveHorairesForDate(horaires, iso)
    .filter((slot) => !speciale || !slot.natureHonoraire || slot.natureHonoraire === 'SPECIALE')
    .filter((slot) => respectsDelay(iso, slot.heureCelebration, type?.delaiMinimumHeures))
    .map((slot) => ({ slot, forfait: forfaitForSlot({ forfaits, type, slot, iso, speciale }) }))
    .filter(({ forfait }) => forfait)
    .sort((a, b) => compareTimeAsc(a.slot.heureCelebration, b.slot.heureCelebration));
}

/** Prochains jours qui ont au moins une messe proposable. */
export function listMassDays({ from, count = 10, maxDays = 400, ...rest }) {
  const min = getMinimumCelebrationDateIso(rest.type?.delaiMinimumHeures);
  let iso = from && from > min ? from : min;
  const days = [];
  for (let i = 0; i < maxDays && days.length < count; i += 1) {
    const slots = slotsForDate({ iso, ...rest });
    if (slots.length) days.push({ iso, slots });
    iso = addDays(iso, 1);
  }
  return days;
}

/** Créneaux possibles pour un jour d’une série (triduum, neuvaine, trentaine). */
export function seriesSlots(horaires, iso, forfait) {
  return resolveHorairesForDate(horaires, iso)
    .filter((slot) => !slot.natureHonoraire || slot.natureHonoraire === forfait?.natureForfait)
    .sort((a, b) => compareTimeAsc(a.heureCelebration, b.heureCelebration));
}

/** Premiers jours possibles d’une série : chaque jour doit avoir une messe. */
export function listSeriesStarts({ horaires, forfait, type, count = 20, maxDays = 180 }) {
  const n = Number(forfait?.nombreCelebration) || 0;
  const window = n === 30 ? 30 : Number(forfait?.nombreJour) || n;
  const days = resolveAllowedDays(type?.joursCelebrationAutorises, forfait?.joursCelebrationAutorises);
  const starts = [];
  let iso = getMinimumCelebrationDateIso(type?.delaiMinimumHeures);
  for (let i = 0; i < maxDays && starts.length < count; i += 1, iso = addDays(iso, 1)) {
    const dates = computeCelebrationDates(iso, days, n);
    if (dates.length !== n || dates.at(-1) > addDays(iso, window - 1)) continue;
    const complete = forfait.heurePersonnalise || dates.every((date, index) => {
      const slots = seriesSlots(horaires, date, forfait);
      return index
        ? slots.length
        : slots.some((slot) => respectsDelay(date, slot.heureCelebration, type?.delaiMinimumHeures));
    });
    if (complete) starts.push({ iso, dates });
  }
  return starts;
}

export function scheduleFromSlot(slot, iso) {
  return {
    horairePublicId: slot?.publicId || '',
    horaireLibelle: slot?.libelle || '',
    heureCelebration: formatTime(slot?.heureCelebration) || '',
    jourSemaine: slot?.jourSemaine || getDayEnumFromDateString(iso) || '',
    heurePersonnalisee: '',
  };
}

/** Champs du brouillon décrivant le type de demande. */
export function typeFields(type) {
  return {
    typeDemandePublicId: type?.publicId || '',
    typeDemandeLibelle: type?.libelle || '',
    typeDemandeDelaiMinimumHeures: type?.delaiMinimumHeures ?? 24,
    typeDemandeJoursCelebrationAutorises: type?.joursCelebrationAutorises || [],
  };
}

/** Champs du brouillon décrivant le tarif. */
export function forfaitFields(forfait) {
  const n = forfait?.nombreCelebration != null ? Number(forfait.nombreCelebration) : null;
  const nature = NATURE_FORFAIT_LABELS[forfait?.natureForfait] || forfait?.nomForfait || '';
  return {
    forfaitTarifPublicId: forfait?.publicId || '',
    forfaitLabel: isMultiCelebrationForfait(n) ? `${nature} · ${getForfaitDureeLabel(n)}` : nature,
    forfaitNature: forfait?.natureForfait || '',
    forfaitHeurePersonnalise: Boolean(forfait?.heurePersonnalise),
    forfaitNombreCelebration: n,
    forfaitNombreJour: forfait?.nombreJour != null ? Number(forfait.nombreJour) : n,
    forfaitMontant: forfait?.montantForfait != null ? Number(forfait.montantForfait) : null,
    forfaitJoursCelebrationAutorises: forfait?.joursCelebrationAutorises || [],
  };
}

export const NO_CELEBRATION = {
  horairePublicId: '',
  horaireLibelle: '',
  horaireHeureCelebration: '',
  horaireJourSemaine: '',
  heurePersonnalisee: '',
  dateDebut: '',
  datesCelebration: [],
  dateSchedules: {},
  prefillFromSchedule: false,
  prefillNatureHonoraire: '',
  /** Vrai quand la messe choisie n’est plus possible et vient d’être retirée. */
  messeRetiree: false,
};

/** Champs du brouillon après le choix d’une messe. */
export function celebrationFields({ iso, slot, forfait }) {
  return {
    ...NO_CELEBRATION,
    ...forfaitFields(forfait),
    dateDebut: iso,
    horairePublicId: slot.publicId,
    horaireLibelle: slot.libelle || '',
    horaireHeureCelebration: formatTime(slot.heureCelebration) || '',
    horaireJourSemaine: slot.jourSemaine || getDayEnumFromDateString(iso) || '',
  };
}
