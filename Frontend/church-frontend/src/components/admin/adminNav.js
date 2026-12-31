import { PERMISSIONS as P } from '../../constants/roles';
import { ROUTES } from '../../constants/routes';

/**
 * Menus de l’espace connecté. « main » : le travail de tous les jours, toujours visible.
 * « groups » : le reste, replié. Les permissions restent celles du backend.
 */
const TODAY = { to: ROUTES.DASHBOARD, label: 'Aujourd’hui', short: 'Aujourd’hui', permission: P.DASHBOARD_VIEW };

const PARISH = {
  main: [
    TODAY,
    { to: ROUTES.REQUESTS, label: 'Demandes', short: 'Demandes', permission: P.DEMAND_READ, count: true },
    { to: ROUTES.CELEBRATION_SHEET, label: 'Intentions à lire', short: 'Intentions', permission: P.DEMAND_READ, parishOnly: true },
    { to: ROUTES.PAYMENTS, label: 'Paiements', permission: P.PAYMENT_READ },
  ],
  groups: [
    {
      label: 'Comptes et quêtes',
      items: [
        { to: ROUTES.TREASURY, label: 'Trésorerie', permission: P.TREASURY_READ },
        { to: '/admin/quetes', label: 'Quêtes et recettes', permission: P.COLLECTION_READ },
        { to: ROUTES.INVOICES, label: 'Factures', permission: P.INVOICE_READ, parishOnly: true },
        { to: ROUTES.PARISH_HISTORY, label: 'Historique', permission: P.PARISH_HISTORY_READ },
      ],
    },
    {
      label: 'Vie de la paroisse',
      items: [
        { to: '/admin/clerge', label: 'Clergé', permission: P.SCHEDULE_READ, parishOnly: true, followUp: true },
        { to: '/admin/liturgie', label: 'Équipes liturgiques', permission: P.SCHEDULE_READ },
        { to: '/admin/pastorale', label: 'Vie pastorale', permission: P.PASTORAL_READ },
        { to: ROUTES.CHOIRS, label: 'Chorales', permission: P.CHOIR_READ },
      ],
    },
    {
      label: 'Réglages',
      items: [
        { to: ROUTES.SCHEDULES, label: 'Horaires', permission: P.SCHEDULE_READ },
        { to: ROUTES.REQUEST_TYPES, label: 'Messes et tarifs', permission: P.REQUEST_TYPE_READ },
        { to: ROUTES.RECEIPT, label: 'Reçu', permission: P.RECEIPT_MANAGE },
        { to: ROUTES.TEAM, label: 'Équipe', permission: P.USER_MANAGE },
      ],
    },
  ],
};

const PLATFORM = {
  main: [
    { to: ROUTES.PLATFORM_HOME, label: 'À faire', short: 'À faire', permission: P.PARISH_READ },
    { to: ROUTES.PARISHES, label: 'Paroisses', short: 'Paroisses', permission: P.PARISH_READ },
    { to: ROUTES.PARISH_INSCRIPTIONS, label: 'Inscriptions', short: 'Inscriptions', permission: P.PARISH_REGISTRATION_READ },
    { to: ROUTES.SUBSCRIPTIONS, label: 'Abonnements', permission: P.SUBSCRIPTION_READ },
    { to: ROUTES.REVERSEMENTS, label: 'Virements', permission: P.FINANCE_READ },
    { to: ROUTES.EARNINGS, label: 'Mes gains', permission: P.FINANCE_READ },
  ],
  groups: [
    {
      label: 'Contrôle',
      items: [
        { to: ROUTES.PLATFORM_DEMANDES, label: 'Toutes les demandes', permission: P.DEMAND_AUDIT },
        { to: ROUTES.ADMINISTRATIVE_AUDIT, label: 'Journal', permission: P.ADMINISTRATIVE_AUDIT_READ },
        { to: ROUTES.MONITORING, label: 'Suivi technique', permission: P.SYSTEM_ADMIN },
      ],
    },
    {
      label: 'Réglages',
      items: [
        { to: ROUTES.USERS, label: 'Utilisateurs', permission: P.USER_MANAGE },
        { to: ROUTES.DEANERIES, label: 'Doyennés', permission: P.DEANERY_MANAGE },
        { to: ROUTES.SAAS_PRICING, label: 'Formules d’abonnement', permission: P.SAAS_PLAN_READ },
        { to: ROUTES.CATALOGUE_MODELE, label: 'Modèle de paroisse', permission: P.SCHEDULE_MANAGE },
        { to: ROUTES.PAYMENT_TYPES, label: 'Moyens de paiement', permission: P.PAYMENT_TYPE_MANAGE },
      ],
    },
  ],
};

/** @returns {{ main: object[], groups: { label: string, items: object[] }[] }} */
export function adminNav({ has, isPlatformUser, isIntervening, followUp = false }) {
  const inParish = !isPlatformUser || isIntervening;
  const visible = (item) => has(item.permission) && !(isPlatformUser && item.parishOnly) && (followUp || !item.followUp);
  const source = inParish ? PARISH : PLATFORM;
  return {
    main: source.main.filter(visible),
    groups: source.groups
      .map((group) => ({ ...group, items: group.items.filter(visible) }))
      .filter((group) => group.items.length > 0),
  };
}
