import { PERMISSIONS as P } from '../../constants/roles';
import { ROUTES } from '../../constants/routes';

/**
 * Menus de l’espace connecté. « main » : le travail de tous les jours, toujours visible.
 * « groups » : le reste, replié. Les permissions restent celles du backend.
 */
const TODAY = { to: ROUTES.DASHBOARD, label: 'Aujourd’hui', short: 'Aujourd’hui', permission: P.DASHBOARD_VIEW };

/** Menu d’une paroisse sans l’agenda commun. À retirer quand toutes les paroisses l’auront. */
const CLASSIC = {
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
        { to: '/admin/clerge', label: 'Clergé', permission: P.SCHEDULE_READ, parishOnly: true, feature: 'liturgyFollowUp' },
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

const AGENDA = { to: '/admin/agenda', label: 'Agenda', short: 'Agenda', permission: P.AGENDA_READ };
const PAYMENTS = { to: ROUTES.PAYMENTS, label: 'Paiements', permission: P.PAYMENT_READ };
const FINANCE = [
  { to: ROUTES.TREASURY, label: 'Trésorerie', permission: P.TREASURY_READ },
  { to: '/admin/quetes', label: 'Quêtes et recettes', permission: P.COLLECTION_READ },
  { to: ROUTES.INVOICES, label: 'Factures', permission: P.INVOICE_READ, parishOnly: true },
];
const LIFE = {
  label: 'Vie de la paroisse',
  items: [
    { to: '/admin/liturgie', label: 'Équipes des messes', permission: P.SCHEDULE_READ },
    { to: '/admin/groupes', label: 'Groupes et chorales', permission: P.PASTORAL_READ },
    { to: '/admin/catechese', label: 'Catéchèse', permission: P.CATECHISM_MANAGE, feature: 'catechism' },
    { to: '/admin/clerge', label: 'Clergé', permission: P.SCHEDULE_READ, parishOnly: true, feature: 'liturgyFollowUp' },
  ],
};

const PARISH = {
  main: [
    TODAY,
    { to: ROUTES.REQUESTS, label: 'Demandes', short: 'Demandes', permission: P.DEMAND_READ, count: true },
    { to: ROUTES.CELEBRATION_SHEET, label: 'Intentions à lire', permission: P.DEMAND_READ, parishOnly: true },
    AGENDA,
  ],
  groups: [
    { label: 'Finances', items: [PAYMENTS, ...FINANCE] },
    LIFE,
    {
      label: 'Réglages',
      items: [
        { to: ROUTES.SCHEDULES, label: 'Horaires des messes', permission: P.SCHEDULE_READ },
        { to: ROUTES.REQUEST_TYPES, label: 'Messes et tarifs', permission: P.REQUEST_TYPE_READ },
        { to: ROUTES.RECEIPT, label: 'Reçu', permission: P.RECEIPT_MANAGE },
        { to: ROUTES.TEAM, label: 'Comptes et accès', permission: P.USER_MANAGE },
        { to: ROUTES.PARISH_HISTORY, label: 'Historique', permission: P.PARISH_HISTORY_READ },
      ],
    },
  ],
};

/** La secrétaire encaisse toute la journée ; le comptable vit dans les comptes. */
const SECRETARY = {
  main: [...PARISH.main, PAYMENTS],
  groups: [{ label: 'Finances', items: FINANCE }, ...PARISH.groups.slice(1)],
};
const ACCOUNTANT = {
  main: [TODAY, { ...PAYMENTS, short: 'Paiements' }, { ...FINANCE[0], short: 'Trésorerie' }, ...FINANCE.slice(1), AGENDA],
  groups: [LIFE],
};
const CATECHIST = {
  main: [
    { to: '/admin/appel', label: 'Faire l’appel', short: 'L’appel', permission: P.CATECHISM_TEACH },
    { to: '/admin/mon-groupe', label: 'Mon groupe', short: 'Mon groupe', permission: P.CATECHISM_TEACH },
    AGENDA,
  ],
  groups: [],
};
const BY_ROLE = { SECRETAIRE: SECRETARY, COMPTABLE_LOCAL: ACCOUNTANT };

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

/** Rubriques de la paroisse : ce que la plateforme lui a ouvert change son menu. */
function parishMenu(role, parish) {
  if (role === 'CATECHISTE') return CATECHIST;
  if (!parish?.parishLife) {
    if (!parish?.catechism) return CLASSIC;
    const [accounts, life, settings] = CLASSIC.groups;
    return { ...CLASSIC, groups: [accounts, { ...life, items: [...life.items, LIFE.items[2]] }, settings] };
  }
  return BY_ROLE[role] || PARISH;
}

/** @returns {{ main: object[], groups: { label: string, items: object[] }[], single: boolean }} single : un seul groupe ouvert à la fois. */
export function adminNav({ has, role, isPlatformUser, isIntervening, parish = null }) {
  const inParish = !isPlatformUser || isIntervening;
  const visible = (item) => has(item.permission) && !(isPlatformUser && item.parishOnly) && (!item.feature || parish?.[item.feature]);
  const source = inParish ? parishMenu(role, parish) : PLATFORM;
  return {
    single: inParish && Boolean(parish?.parishLife),
    main: source.main.filter(visible),
    groups: source.groups
      .map((group) => ({ ...group, items: group.items.filter(visible) }))
      .filter((group) => group.items.length > 0),
  };
}
