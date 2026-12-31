/**
 * Rôles applicatifs. Les permissions effectives ne sont PAS calculées ici :
 * elles viennent du backend dans la session authentifiée.
 */
export const ROLES = {
  CURE: 'CURE',
  VICAIRE: 'VICAIRE',
  CATECHISTE: 'CATECHISTE',
  SECRETAIRE: 'SECRETAIRE',
  ADMIN: 'ADMIN',
  COMPTABLE_LOCAL: 'COMPTABLE_LOCAL',
  COMPTABLE: 'COMPTABLE',
  SUPER_ADMIN: 'SUPER_ADMIN',
};

export const ROLE_LABELS = {
  CURE: 'Curé',
  VICAIRE: 'Vicaire',
  CATECHISTE: 'Catéchiste',
  SECRETAIRE: 'Secrétaire',
  ADMIN: 'Administrateur',
  COMPTABLE_LOCAL: 'Comptable paroissial',
  COMPTABLE: 'Comptable plateforme',
  SUPER_ADMIN: 'Super administrateur',
};

export const ROLE_DESCRIPTIONS = {
  CURE: 'Curé - Consultation et validation des demandes',
  VICAIRE: 'Vicaire - Mêmes droits que le curé',
  CATECHISTE: 'Catéchiste - Appel et suivi de ses groupes',
  SECRETAIRE: 'Secrétaire - Demandes et encaissements en caisse',
  ADMIN: 'Administrateur - Gestion complète de sa paroisse et de son équipe',
  COMPTABLE_LOCAL: 'Comptable paroissial - Réception des espèces, trésorerie locale et demandes de virement',
  COMPTABLE: 'Comptable plateforme - Abonnements, reversements et catalogue par défaut',
  SUPER_ADMIN: 'Super Administrateur - Administration de la plateforme et assistance aux paroisses',
};

/** Noms publics des authorities RBAC du backend. */
export const PERMISSIONS = {
  PASTORAL_READ: 'pastoral:read',
  PASTORAL_MANAGE: 'pastoral:manage',
  PASTORAL_CONTACTS: 'pastoral:contacts',
  PASTORAL_PUBLISH: 'pastoral:publish',
  DASHBOARD_VIEW: 'dashboard:view',
  DEMAND_READ: 'demand:read',
  DEMAND_EDIT: 'demand:edit',
  DEMAND_DELETE: 'demand:delete',
  DEMAND_VALIDATE: 'demand:validate',
  DEMAND_AUDIT: 'demand:audit',
  DEMAND_DATE_MANAGE: 'demand-date:manage',
  PAYMENT_READ: 'payment:read',
  PAYMENT_MANAGE: 'payment:manage',
  PAYMENT_DELETE: 'payment:delete',
  COLLECTION_READ: 'collection:read',
  COLLECTION_WRITE: 'collection:write',
  COLLECTION_VALIDATE: 'collection:validate',
  COLLECTION_CLOSE: 'collection:close',
  TREASURY_READ: 'treasury:read',
  TREASURY_MANAGE: 'treasury:manage',
  PAYOUT_MANAGE: 'payout:manage',
  SUBSCRIPTION_READ: 'subscription:read',
  SUBSCRIPTION_CHECKOUT: 'subscription:checkout',
  SUBSCRIPTION_ACTIVATE: 'subscription:activate',
  SUBSCRIPTION_MANAGE: 'subscription:manage',
  RECEIPT_MANAGE: 'receipt:manage',
  INVOICE_READ: 'invoice:read',
  INVOICE_MANAGE: 'invoice:manage',
  SCHEDULE_READ: 'schedule:read',
  SCHEDULE_MANAGE: 'schedule:manage',
  LITURGY_MANAGE: 'liturgy:manage',
  LITURGY_VALIDATE: 'liturgy:validate',
  CELEBRATION_MANAGE: 'celebration:manage',
  CELEBRATION_SCHEDULE_MANAGE: 'celebration-schedule:manage',
  REQUEST_TYPE_READ: 'request-type:read',
  REQUEST_TYPE_MANAGE: 'request-type:manage',
  PRICING_READ: 'pricing:read',
  PRICING_MANAGE: 'pricing:manage',
  USER_MANAGE: 'user:manage',
  PARISH_READ: 'parish:read',
  PARISH_MANAGE: 'parish:manage',
  PARISH_SETTINGS_MANAGE: 'parish-settings:manage',
  PARISH_ACCESS_MANAGE: 'parish-access:manage',
  PARISH_REGISTRATION_READ: 'parish-registration:read',
  PARISH_REGISTRATION_MANAGE: 'parish-registration:manage',
  DEANERY_MANAGE: 'deanery:manage',
  CHOIR_READ: 'choir:read',
  CHOIR_MANAGE: 'choir:manage',
  CHOIR_INVITE: 'choir:invite',
  PAYMENT_TYPE_MANAGE: 'payment-type:manage',
  FINANCE_READ: 'finance:read',
  SAAS_PLAN_READ: 'saas-plan:read',
  SAAS_PLAN_MANAGE: 'saas-plan:manage',
  AGENDA_READ: 'agenda:read',
  PROGRAM_VALIDATE: 'program:validate',
  CATECHISM_TEACH: 'catechism:teach',
  CATECHISM_MANAGE: 'catechism:manage',
  CATECHISM_ADMIT: 'catechism:admit',
  PROFILE_READ: 'profile:read',
  ADMINISTRATIVE_AUDIT_READ: 'administrative-audit:read',
  PARISH_HISTORY_READ: 'parish-history:read',
  SYSTEM_ADMIN: 'system:admin',
};

export const ROLE_TAGS = {
  CURE: 'ROLE_CURE',
  VICAIRE: 'ROLE_VICAIRE',
  CATECHISTE: 'ROLE_CATECHISTE',
  SECRETAIRE: 'ROLE_SECRETAIRE',
  ADMIN: 'ROLE_ADMIN',
  COMPTABLE_LOCAL: 'ROLE_COMPTABLE_LOCAL',
  COMPTABLE: 'ROLE_COMPTABLE',
  SUPER_ADMIN: 'ROLE_SUPER_ADMIN',
};

/** Identité de rôle uniquement. Ne pas utiliser comme substitut aux permissions métier. */
export function isAdmin(role) {
  return role === ROLES.ADMIN || role === ROLES.SUPER_ADMIN;
}

export function isSuperAdmin(role) {
  return role === ROLES.SUPER_ADMIN;
}
