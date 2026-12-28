import { compareTimeAsc } from './formatTime';

/** Messes d’une paroisse pour un jour de la semaine à venir ({ day, iso }), dans l’ordre. */
export function parishSlots(parish, { day, iso }) {
  return (parish?.horaires || [])
    .filter((slot) => (slot.date ? String(slot.date).slice(0, 10) === iso : slot.jourSemaine === day))
    .sort((a, b) => compareTimeAsc(a.heureCelebration, b.heureCelebration));
}
