export const ACTION_LABELS = {
  PARISH_REGISTRATION_APPROVED: 'Inscription approuvée',
  PARISH_REGISTRATION_REJECTED: 'Inscription rejetée',
  SUBSCRIPTION_MANUALLY_ACTIVATED: 'Abonnement activé',
  SUBSCRIPTION_EXTENDED: 'Abonnement prolongé',
  SUBSCRIPTION_PENDING_CANCELLED: 'Paiement annulé',
  SUBSCRIPTION_TERMINATED: 'Abonnement résilié',
  AUDIT_EXPORTED: 'Journal exporté',
  USER_PROFILE_UPDATED: 'Profil modifié',
  DEMAND_CREATED: 'Demande créée',
  DEMAND_UPDATED: 'Demande modifiée',
  DEMAND_INTENTION_UPDATED: 'Intention modifiée',
  DEMAND_PAYMENT_MODE_CHANGED: 'Mode de paiement modifié',
  DEMAND_VALIDATION_UPDATED: 'Validation de demande modifiée',
  ONLINE_CHECKOUT_CREATED: 'Paiement en ligne commencé',
  ACCESS_DENIED: 'Accès refusé',
  AUTHENTICATION_FAILED: 'Connexion refusée',
  PAYMENT_CREATED: 'Paiement enregistré',
  PAYMENT_UPDATED: 'Paiement modifié',
  PAYMENT_DELETED: 'Paiement supprimé',
  CASH_COLLECTED: 'Encaissement en espèces',
  CASH_CANCELLED: 'Encaissement annulé',
  CASH_DRAWER_CLOSED: 'Caisse clôturée',
  CASH_DRAWER_RECEIVED: 'Argent de la caisse reçu',
  CASH_DRAWER_RETURNED: 'Caisse renvoyée à recompter',
  ONLINE_PAYMENT_CONFIRMED: 'Paiement en ligne confirmé',
  ONLINE_PAYMENT_FAILED: 'Paiement en ligne échoué',
  DEMAND_CANCELLED: 'Demande annulée',
  USER_PASSWORD_CHANGED: 'Mot de passe changé',
  USER_CREATED: 'Utilisateur créé',
  USER_UPDATED: 'Utilisateur modifié',
  USER_DELETED: 'Utilisateur supprimé',
  PARISH_ACCESS_GRANTED: 'Accès paroissial accordé',
  PARISH_ACCESS_UPDATED: 'Accès paroissial modifié',
  PARISH_ACCESS_REVOKED: 'Accès paroissial révoqué',
  PARISH_LITURGY_FOLLOW_UP: 'Suivi des équipes et clergé ouvert ou fermé',
  PARISH_LIFE_OPENED: 'Agenda et programmes des groupes ouverts ou fermés',
  PARISH_CATECHISM_OPENED: 'Catéchèse ouverte ou fermée',
  PARISH_BANK_ACCOUNT_CHANGED: 'Compte bancaire modifié',
  PAYOUT_REQUESTED: 'Virement demandé',
  PAYOUT_PAID: 'Virement payé',
  PAYOUT_REJECTED: 'Virement rejeté',
  LITURGY_EVENT_CREATED: 'Office ajouté',
  LITURGY_EVENT_UPDATED: 'Office modifié',
  LITURGY_STATUS_CHANGED: 'Statut d’un office modifié',
  LITURGY_ASSIGNMENTS_CHANGED: 'Équipe liturgique modifiée',
  LITURGY_ROLE_CHANGED: 'Service liturgique modifié',
  LITURGY_PARTICIPANT_CREATED: 'Intervenant ajouté',
  LITURGY_PARTICIPANT_UPDATED: 'Intervenant modifié',
  LITURGY_PARTICIPANT_ACTIVATION: 'Intervenant activé ou désactivé',
  LITURGY_ABSENCE_CREATED: 'Indisponibilité ajoutée',
  LITURGY_ABSENCE_REMOVED: 'Indisponibilité retirée',
  LITURGY_PROGRAMME_SYNC: 'Planning actualisé',
  LITURGY_PROGRAMME_REMOVED: 'Messe retirée du planning',
  LITURGY_ANSWER: 'Réponse d’un intervenant notée',
  LITURGY_PSALM: 'Psaume chanté ou lu',
  LITURGY_ATTENDANCE: 'Présences à la messe notées',
  CLERGY_ADDED: 'Membre du clergé ajouté',
  CLERGY_UPDATED: 'Fiche du clergé modifiée',
  CLERGY_DEPARTURE: 'Nouvelle nomination notée',
  CLERGY_REMOVED: 'Fiche du clergé retirée',
  CLERGY_VISIBILITY: 'Liste publique du clergé affichée ou masquée',
  USER_ACCESS_END_CHANGED: 'Dernier jour d’accès modifié',
  COLLECTION_CREATED: 'Comptage créé',
  COLLECTION_UPDATED: 'Comptage modifié',
  COLLECTION_SUBMITTED: 'Comptage envoyé pour validation',
  COLLECTION_VALIDATED: 'Comptage validé',
  COLLECTION_RETURNED: 'Comptage renvoyé en brouillon',
  COLLECTION_CANCELLED: 'Comptage annulé',
  COLLECTION_REVERSED: 'Comptage corrigé par une ligne inverse',
  COLLECTION_MONTH_CLOSED: 'Mois de quêtes clôturé',
  COLLECTION_CATEGORY_CHANGED: 'Catégorie de recette modifiée',
};

const TARGET_LABELS = {
  USERS: 'utilisateur',
  USER: 'utilisateur',
  PAROISSE: 'paroisse',
  PAROISSE_ACCESS: 'accès paroissial',
  DEMANDE: 'demande',
  DEMANDE_DATE: 'date de demande',
  FACTURE: 'facture',
  DETAILS_PAIEMENT: 'paiement',
  PAYMENT: 'paiement',
  COMPTE_PAROISSE: 'compte paroissial',
  ECRITURE_COMPTABLE: 'écriture comptable',
  DEMANDE_REVERSEMENT: 'virement',
  PAROISSE_ABONNEMENT: 'abonnement',
  SUBSCRIPTION: 'abonnement',
  TYPE_DEMANDE: 'type de demande',
  FORFAIT_TARIF: 'tarif',
  HORAIRE: 'horaire',
  CHORALE: 'chorale',
  CHORALE_INVITATION: 'invitation de chorale',
  TYPE_DEMANDE_JOUR_AUTORISE: 'jours autorisés',
  FORFAIT_TARIF_JOUR_AUTORISE: 'jours du tarif',
  COLLECTION: 'quête',
  LITURGY: 'planning liturgique',
  CLERGY: 'clergé',
  PASTORAL: 'vie pastorale',
  CATECHISM: 'catéchèse',
  CATECHISM_SETTING: 'durées de la catéchèse',
  CATECHISM_YEAR: 'année de catéchèse',
  CATECHISM_GROUP: 'groupe de catéchèse',
  CATECHISM_PERSON: 'fiche de catéchèse',
  CATECHISM_ENROLMENT: 'inscription à la catéchèse',
  CATECHISM_TEACHER: 'catéchiste',
  CATECHISM_GROUP_TEACHER: 'catéchiste d’un groupe',
  CATECHISM_SESSION: 'appel de catéchèse',
  CATECHISM_SACRAMENT: 'admission à un sacrement',
  HTTP: 'accès au site',
};

export function targetLabel(value) {
  const label = TARGET_LABELS[value] || String(value || '').replaceAll('_', ' ').toLowerCase();
  return label.charAt(0).toUpperCase() + label.slice(1);
}

function showValue(value) {
  if (value == null || value === '') return 'vide';
  if (value === true) return 'oui';
  if (value === false) return 'non';
  return typeof value === 'object' ? JSON.stringify(value) : String(value);
}

/** Champs réellement modifiés : { before, after } → lignes « champ : avant → après ». */
export function changedFields(changes) {
  if (!changes) return [];
  if (!('before' in changes) && !('after' in changes)) {
    return Object.entries(changes).map(([key, value]) => ({ key, after: showValue(value) }));
  }
  const before = changes.before || {};
  const after = changes.after || {};
  return [...new Set([...Object.keys(before), ...Object.keys(after)])]
    .filter((key) => JSON.stringify(before[key] ?? null) !== JSON.stringify(after[key] ?? null))
    .map((key) => ({
      key,
      before: changes.before ? showValue(before[key]) : null,
      after: changes.after ? showValue(after[key]) : 'supprimé',
    }));
}

export function actionLabel(value) {
  if (ACTION_LABELS[value]) return ACTION_LABELS[value];
  const match = /^DB_(INSERT|UPDATE|DELETE)_(.+)$/.exec(value || '');
  if (match) {
    const verbs = { INSERT: 'Création', UPDATE: 'Modification', DELETE: 'Suppression' };
    return `${verbs[match[1]]} : ${TARGET_LABELS[match[2]] || 'paramètre'}`;
  }
  return value;
}
