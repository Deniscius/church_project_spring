/** Libellés métier des statuts de paiement, tels qu'attendus au secrétariat. */
export const PAYMENT_STATUS_LABELS = {
  NON_PAYE: 'Non payée',
  EN_ATTENTE: 'Paiement en cours',
  PAYE: 'Payée',
  ECHOUE: 'Échouée',
};

export function paymentStatusLabel(status) {
  return PAYMENT_STATUS_LABELS[status] || status || '—';
}

/**
 * Libellés par défaut des étiquettes, pour ne jamais afficher un code interne.
 * EN_ATTENTE est générique ici : pour un paiement, passer paymentStatusLabel().
 */
const BADGE_LABELS = {
  ...PAYMENT_STATUS_LABELS,
  EN_ATTENTE: 'En attente',
  VALIDEE: 'Validée',
  REJETEE: 'Rejetée',
  REJETE: 'Rejetée',
  ANNULEE: 'Annulée',
  TERMINEE: 'Terminée',
  SUPPRIMEE: 'Archivée',
  ACTIVE: 'Actif',
  INACTIVE: 'Inactif',
};

export function badgeLabel(status) {
  return BADGE_LABELS[status] || status || '—';
}

/**
 * Cycle de vie commercial d'une paroisse, aligné sur l'enum StatutTenant du
 * backend. « Sans abonnement » : paroisse du diocèse connue de l’annuaire, pas encore inscrite.
 */
export const TENANT_STATUS_LABELS = {
  PROSPECT: 'Sans abonnement',
  EN_ATTENTE_PAIEMENT: 'Paiement attendu',
  ACTIVE: 'Abonnée',
  EN_TOLERANCE: 'Abonnement fini',
  SUSPENDUE: 'Accès fermé',
  RESILIEE: 'Abonnement arrêté',
};

export function tenantStatusLabel(statut) {
  return TENANT_STATUS_LABELS[statut] || statut || '—';
}

export function getBadgeClass(status) {
  if (!status) return 'badge';
  const normalized = String(status).toUpperCase()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '');
  if (normalized === 'PROSPECT') return 'badge';
  if (['VALIDEE', 'PAYE', 'TRAITEE', 'TERMINEE', 'ACTIVE', 'APPROUVEE'].includes(normalized)) return 'badge success';
  if (
    ['REJETEE', 'ECHEC', 'ECHOUE', 'INACTIVE', 'EXPIRED', 'ABONNEMENT EXPIRE',
      'SUSPENDUE', 'RESILIEE', 'SUPPRIMEE', 'ANNULEE'].includes(normalized)
  ) {
    return 'badge danger';
  }
  if (
    ['NON_PAYE', 'EN_ATTENTE', 'PENDING_SUB', 'SOUMISE', 'EN ATTENTE ABO.'].includes(normalized)
    || normalized.includes('ATTENTE')
  ) {
    return 'badge warning';
  }
  return 'badge warning';
}

