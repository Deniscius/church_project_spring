import { isMultiCelebrationForfait } from '../constants/enums';
import { formatHeure } from './formatTime';
import { formatJour, majuscule } from './formatDate';

/** « Vendredi 8 janvier, 18 h 30 » ou « 9 messes, du … au … ». */
function describe(dates, heure) {
  if (!dates.length) return '';
  if (dates.length > 1) {
    return `${dates.length} messes, du ${formatJour(dates[0])} au ${formatJour(dates.at(-1))}`;
  }
  return [majuscule(formatJour(dates[0])), formatHeure(heure)].filter(Boolean).join(', ');
}

export function draftCelebration(draft) {
  if (isMultiCelebrationForfait(draft.forfaitNombreCelebration)) {
    return describe(draft.datesCelebration || [], '');
  }
  return describe(
    draft.dateDebut ? [draft.dateDebut] : [],
    draft.heurePersonnalisee || draft.horaireHeureCelebration
  );
}

/** Messes d’une demande enregistrée, dans l’ordre. */
export function celebrationsOf(demande) {
  const slots = demande?.celebrationSlots?.length
    ? demande.celebrationSlots
    : (demande?.datesCelebration || []).map((date) => ({ date, heure: demande.horaireHeure, celebre: false }));
  return [...slots].sort((a, b) => String(a.date).localeCompare(String(b.date)));
}

export function demandeCelebration(demande) {
  const slots = celebrationsOf(demande);
  return describe(slots.map((slot) => slot.date), slots[0]?.heure);
}
