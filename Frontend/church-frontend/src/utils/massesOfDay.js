import { compareTimeAsc, formatTime } from './formatTime';

/**
 * Messes d’un jour : les heures du programme, plus celles qui n’y sont pas
 * mais portent déjà une intention.
 */
export function massesOfDay(slots, celebrations) {
  const byTime = new Map();
  const at = (heure, libelle) => {
    const key = formatTime(heure) || '';
    if (!byTime.has(key)) byTime.set(key, { key, heure, libelle: libelle || '', items: [] });
    return byTime.get(key);
  };
  (slots || []).forEach((slot) => at(slot.heureCelebration, slot.libelle));
  (celebrations || []).forEach((item) => at(item.heureCelebration, item.horaireLibelle).items.push(item));
  return [...byTime.values()].sort((a, b) => compareTimeAsc(a.heure, b.heure));
}

export const intentionCount = (count) => (count ? `${count} intention${count > 1 ? 's' : ''}` : 'Aucune intention');
