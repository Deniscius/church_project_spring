/**
 * Préremplissage du brouillon demande depuis l'accueil / horaires publics.
 * Écrit dans sessionStorage avant navigation vers /demande (hors Provider).
 */
import { findNextAllowedDate, getMinimumCelebrationDateIso } from './schedulingUtils';

export const DRAFT_STORAGE_KEY = 'public_demande_draft_v4';

export function suggestCelebrationDateFromWeekday(jourSemaine, delaiMinimumHeures = 24) {
  if (!jourSemaine) return '';
  const minIso = getMinimumCelebrationDateIso(delaiMinimumHeures);
  return findNextAllowedDate(minIso, [jourSemaine]) || '';
}

/**
 * @param {object} params
 * @param {string} [params.paroissePublicId]
 * @param {string} [params.paroisseNom]
 * @param {string} [params.horairePublicId]
 * @param {string} [params.horaireLibelle]
 * @param {string} [params.heureCelebration]
 * @param {string} [params.jourSemaine]
 * @param {string} [params.dateIso] Date calendaire exacte (yyyy-mm-dd) si connue
 * @param {string} [params.natureHonoraire] NORMALE | DOMINICALE | SPECIALE
 * @param {number} [params.delaiMinimumHeures]
 */
export function seedDemandeDraftFromSchedule({
  paroissePublicId,
  paroisseNom,
  horairePublicId,
  horaireLibelle,
  heureCelebration,
  jourSemaine,
  dateIso,
  natureHonoraire,
  delaiMinimumHeures = 24,
} = {}) {
  if (!paroissePublicId) return;
  try {
    let current = {};
    const raw = sessionStorage.getItem(DRAFT_STORAGE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw);
      if (parsed && typeof parsed === 'object') current = parsed;
    }
    const exactDate = dateIso && /^\d{4}-\d{2}-\d{2}$/.test(String(dateIso).slice(0, 10))
      ? String(dateIso).slice(0, 10)
      : '';
    const dateDebut = exactDate || suggestCelebrationDateFromWeekday(jourSemaine, delaiMinimumHeures);
    const next = {
      ...current,
      paroissePublicId,
      paroisseNom: paroisseNom || current.paroisseNom || '',
      // Nouveau créneau : on repart sur une formule compatible (auto-appliquée ensuite).
      typeDemandePublicId: '',
      typeDemandeLibelle: '',
      typeDemandeDelaiMinimumHeures: delaiMinimumHeures ?? 24,
      typeDemandeJoursCelebrationAutorises: [],
      forfaitTarifPublicId: '',
      forfaitLabel: '',
      forfaitNature: '',
      forfaitHeurePersonnalise: false,
      forfaitNombreCelebration: null,
      forfaitNombreJour: null,
      forfaitMontant: null,
      forfaitJoursCelebrationAutorises: [],
      demandeSpeciale: false,
      datesCelebration: [],
      dateSchedules: {},
      horairePublicId: horairePublicId || '',
      horaireLibelle: horaireLibelle || '',
      horaireHeureCelebration: heureCelebration || '',
      horaireJourSemaine: jourSemaine || '',
      heurePersonnalisee: '',
      dateDebut: dateDebut || '',
      prefillNatureHonoraire: natureHonoraire || '',
      prefillFromSchedule: Boolean(horairePublicId || jourSemaine || natureHonoraire),
    };
    sessionStorage.setItem(DRAFT_STORAGE_KEY, JSON.stringify(next));
  } catch {
    /* ignore quota / private mode */
  }
}

/** URL de demande : les UUID restent en sessionStorage (pas dans la barre d’adresse). */
export function buildDemandePrefillPath() {
  return '/demande';
}

/**
 * Choisit un type « messe unique » plutôt qu’un triduum/neuvaine/trentaine.
 */
export function pickPreferredTypeDemande(types = []) {
  if (!types?.length) return null;
  const scored = types.map((t) => {
    const lib = String(t.libelle || '').toLowerCase();
    let score = 0;
    if (lib.includes('trentaine')) score -= 30;
    else if (lib.includes('neuvaine')) score -= 20;
    else if (lib.includes('triduum')) score -= 10;
    if (lib.includes('messe') || lib.includes('intention') || lib.includes('eucharist')) score += 5;
    return { t, score };
  });
  scored.sort((a, b) => b.score - a.score);
  return scored[0]?.t || types[0];
}
