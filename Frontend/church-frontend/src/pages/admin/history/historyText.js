import { ROUTES } from '../../../constants/routes';

/** Phrases courtes, au passé : elles se lisent avec le nom de la personne juste dessous. */
const ACTIONS = {
  PAYOUT_REQUESTED: 'Virement demandé',
  PAYOUT_PAID: 'Virement fait',
  PAYOUT_REJECTED: 'Virement refusé',
  PARISH_BANK_ACCOUNT_CHANGED: 'Compte bancaire modifié',
  CASH_COLLECTED: 'Espèces encaissées',
  CASH_CANCELLED: 'Encaissement annulé',
  CASH_DRAWER_CLOSED: 'Caisse clôturée',
  CASH_DRAWER_RECEIVED: 'Argent de la caisse reçu',
  CASH_DRAWER_RETURNED: 'Caisse renvoyée à recompter',
  ONLINE_PAYMENT_CONFIRMED: 'Paiement en ligne reçu',
  PAYMENT_CREATED: 'Paiement enregistré',
  PAYMENT_UPDATED: 'Paiement modifié',
  PAYMENT_DELETED: 'Paiement supprimé',
  COLLECTION_CREATED: 'Quête saisie',
  COLLECTION_UPDATED: 'Quête modifiée',
  COLLECTION_SUBMITTED: 'Quête envoyée au contrôle',
  COLLECTION_VALIDATED: 'Quête validée',
  COLLECTION_RETURNED: 'Quête à corriger',
  COLLECTION_CANCELLED: 'Quête annulée',
  COLLECTION_REVERSED: 'Quête corrigée',
  COLLECTION_MONTH_CLOSED: 'Mois de quêtes clôturé',
  DEMAND_CREATED: 'Demande reçue',
  DEMAND_UPDATED: 'Demande modifiée',
  DEMAND_INTENTION_UPDATED: 'Intention corrigée',
  DEMAND_PAYMENT_MODE_CHANGED: 'Moyen de paiement changé',
  DEMAND_VALIDATION_UPDATED: 'Messe spéciale acceptée ou refusée',
  DEMAND_CANCELLED: 'Demande annulée',
  PARISH_ACCESS_GRANTED: 'Accès donné',
  PARISH_ACCESS_UPDATED: 'Accès modifié',
  PARISH_ACCESS_REVOKED: 'Accès retiré',
  DB_INSERT_HORAIRE: 'Horaire ajouté',
  DB_UPDATE_HORAIRE: 'Horaire modifié',
  DB_DELETE_HORAIRE: 'Horaire supprimé',
  DB_INSERT_TYPE_DEMANDE: 'Type de messe ajouté',
  DB_UPDATE_TYPE_DEMANDE: 'Type de messe modifié',
  DB_DELETE_TYPE_DEMANDE: 'Type de messe supprimé',
  DB_INSERT_FORFAIT_TARIF: 'Tarif ajouté',
  DB_UPDATE_FORFAIT_TARIF: 'Tarif modifié',
  DB_DELETE_FORFAIT_TARIF: 'Tarif supprimé',
};
const ONLINE = ['DEMAND_CREATED', 'ONLINE_PAYMENT_CONFIRMED'];

export const historyTitle = (line) => {
  const title = ACTIONS[line.action] || 'Autre action';
  return line.membre ? `${title} : ${line.membre}` : title;
};

export const historyAuthor = (line) => line.auteur || (ONLINE.includes(line.action) ? 'Fidèle, en ligne' : 'Automatique');

/** Fiche à ouvrir ; rien pour un élément supprimé. */
export function historyLink(line) {
  if (!line.element || /CANCELLED|DELETED/.test(line.action)) return null;
  if (line.action.startsWith('DEMAND_')) return ROUTES.REQUEST_DETAILS.replace(':id', line.element);
  if (/^(CASH_COLLECTED|ONLINE_PAYMENT|PAYMENT_)/.test(line.action)) return ROUTES.PAYMENT_DETAILS.replace(':id', line.element);
  return null;
}
