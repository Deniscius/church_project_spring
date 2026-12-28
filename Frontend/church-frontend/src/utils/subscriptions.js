import { formatCurrency } from './formatCurrency';
import { formatDate } from './formatDate';

const PLANS = { MENSUEL: 'Mensuel', SEMESTRIEL: 'Semestriel', ANNUEL: 'Annuel' };
const ORIGINS = { SASPAY: 'payé en ligne', FEDAPAY: 'payé en ligne', MANUEL: 'paiement reçu directement', PROLONGATION: 'jours offerts' };

export const days = (count) => `${count} jour${count > 1 ? 's' : ''}`;
export const months = (count) => `${count} mois`;
export const planName = (code, offers = []) => offers.find((offer) => offer.code === code)?.nom || PLANS[code] || code || '';
export const offerLine = (offer) => `${formatCurrency(offer.montantXof)} pour ${months(offer.dureeMois)}`;

const isLate = (row) => row.statut === 'EXPIRE' || row.enTolerance;

/** Listes de travail, de la plus urgente à la plus calme. */
export const SUBSCRIPTION_VIEWS = [
  { value: 'RETARD', label: 'En retard', match: isLate },
  { value: 'BIENTOT', label: 'Bientôt à renouveler', match: (row) => row.statut === 'ACTIF' && row.echeanceProche && !isLate(row) },
  { value: 'ATTENTE', label: 'Paiement attendu', match: (row) => row.statut === 'EN_ATTENTE' },
  { value: 'AJOUR', label: 'À jour', match: (row) => row.statut === 'ACTIF' && !row.echeanceProche && !isLate(row) },
  { value: 'TOUS', label: 'Tous', match: () => true },
];

/** Où en est l’abonnement, en quelques mots. due : il y a quelque chose à faire. */
export function subscriptionState(row) {
  if (!row) return { label: 'Aucun abonnement' };
  const left = row.joursRestants;
  if (isLate(row)) {
    const late = left == null ? 0 : Math.abs(left);
    return { label: late ? `Fini depuis ${days(late)}` : 'Fini', due: true };
  }
  if (row.statut === 'EN_ATTENTE') return { label: 'Paiement attendu', due: true };
  if (row.statut === 'ANNULE') return { label: 'Annulé' };
  if (left == null) return { label: 'En cours' };
  return { label: left > 0 ? `Encore ${days(left)}` : 'Finit aujourd’hui', due: row.echeanceProche };
}

export function lastActivation(row) {
  if (!row?.activatedAt) return '';
  return [formatDate(row.activatedAt), ORIGINS[row.activationSource], row.activatedByNom ? `par ${row.activatedByNom}` : ''].filter(Boolean).join(', ');
}
