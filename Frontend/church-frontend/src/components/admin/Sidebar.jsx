import React from 'react';
import { NavLink } from 'react-router-dom';
import { useAuth } from '../../hooks/useAuth';
import { usePermissions } from '../../hooks/usePermissions';
import { useTenant } from '../../hooks/useTenant';
import { PERMISSIONS } from '../../constants/roles';
import { ROUTES } from '../../constants/routes';
import { formatRole } from '../../utils/roleMapper';
import { useUIStore } from '../../store/ui.context';
import AppIcon from '../ui/AppIcon';
import BrandLogo from '../ui/BrandLogo';

/** Menus regroupés par usage. Les permissions restent celles du backend. */
const DAILY = [
  { to: '/admin/dashboard', label: 'Tableau de bord', icon: 'dashboard', permission: PERMISSIONS.DASHBOARD_VIEW },
  { to: '/admin/demandes', label: 'Demandes', icon: 'requests', permission: PERMISSIONS.DEMAND_READ },
  { to: '/admin/feuille-intentions', label: 'Feuille d’intentions', icon: 'celebrations', permission: PERMISSIONS.DEMAND_READ, parishOnly: true },
  { to: '/admin/liturgie', label: 'Planning liturgique', icon: 'schedules', permission: PERMISSIONS.SCHEDULE_READ },
];

const MONEY = [
  { to: '/admin/paiements', label: 'Paiements', icon: 'payments', permission: PERMISSIONS.PAYMENT_READ },
  { to: '/admin/factures', label: 'Factures', icon: 'invoices', permission: PERMISSIONS.INVOICE_READ, parishOnly: true },
  { to: '/admin/tresorerie', label: 'Trésorerie', icon: 'treasury', permission: PERMISSIONS.TREASURY_READ },
  { to: '/admin/quetes', label: 'Quêtes et recettes', icon: 'treasury', permission: PERMISSIONS.COLLECTION_READ },
];

const PARISH_LIFE = [
  { to: '/admin/pastorale', label: 'Vie pastorale', icon: 'team', permission: PERMISSIONS.PASTORAL_READ },
  { to: ROUTES.CHOIRS, label: 'Chorales', icon: 'team', permission: PERMISSIONS.CHOIR_READ },
];

const SETTINGS = [
  { to: '/admin/horaires', label: 'Horaires', icon: 'schedules', permission: PERMISSIONS.SCHEDULE_READ },
  { to: '/admin/types-demandes', label: 'Types de demandes', icon: 'types', permission: PERMISSIONS.REQUEST_TYPE_READ },
  { to: '/admin/forfaits', label: 'Forfaits', icon: 'pricing', permission: PERMISSIONS.PRICING_READ },
  { to: '/admin/recu', label: 'Reçu', icon: 'invoices', permission: PERMISSIONS.RECEIPT_MANAGE },
  { to: '/admin/equipe', label: 'Équipe', icon: 'team', permission: PERMISSIONS.USER_MANAGE },
  { to: '/admin/profil', label: 'Mon profil', icon: 'profile', permission: PERMISSIONS.PROFILE_READ, parishOnly: true },
];

const parishSections = [
  { label: 'Au quotidien', items: DAILY },
  { label: 'Argent', items: MONEY },
  { label: 'Vie de la paroisse', items: PARISH_LIFE },
  { label: 'Réglages', items: SETTINGS },
];

const platformSections = [
  {
    label: 'Paroisses',
    items: [
      { to: ROUTES.PARISHES, label: 'Paroisses', icon: 'parishes', permission: PERMISSIONS.PARISH_READ },
      { to: ROUTES.PARISH_INSCRIPTIONS, label: 'Inscriptions', icon: 'parishes', permission: PERMISSIONS.PARISH_REGISTRATION_READ },
      { to: ROUTES.DEANERIES, label: 'Doyennés', icon: 'deaneries', permission: PERMISSIONS.DEANERY_MANAGE },
    ],
  },
  {
    label: 'Argent',
    items: [
      { to: ROUTES.EARNINGS, label: 'Mes gains', icon: 'treasury', permission: PERMISSIONS.FINANCE_READ },
      { to: ROUTES.SUBSCRIPTIONS, label: 'Abonnements', icon: 'invoices', permission: PERMISSIONS.SUBSCRIPTION_READ },
      { to: ROUTES.SAAS_PRICING, label: 'Formules d’abonnement', icon: 'pricing', permission: PERMISSIONS.SAAS_PLAN_READ },
      { to: ROUTES.REVERSEMENTS, label: 'Reversements', icon: 'payments', permission: PERMISSIONS.FINANCE_READ },
    ],
  },
  {
    label: 'Contrôle',
    items: [
      { to: ROUTES.PLATFORM_DEMANDES, label: 'Toutes les demandes', icon: 'requests', permission: PERMISSIONS.DEMAND_AUDIT },
      { to: ROUTES.ADMINISTRATIVE_AUDIT, label: 'Journal administratif', icon: 'requests', permission: PERMISSIONS.ADMINISTRATIVE_AUDIT_READ },
      { to: ROUTES.MONITORING, label: 'Suivi technique', icon: 'activity', permission: PERMISSIONS.SYSTEM_ADMIN },
    ],
  },
  {
    label: 'Réglages',
    items: [
      { to: ROUTES.USERS, label: 'Utilisateurs', icon: 'users', permission: PERMISSIONS.USER_MANAGE },
      { to: ROUTES.PARISH_ACCESS, label: 'Accès aux paroisses', icon: 'access', permission: PERMISSIONS.PARISH_ACCESS_MANAGE },
      { to: ROUTES.CATALOGUE_MODELE, label: 'Catalogue par défaut', icon: 'pricing', permission: PERMISSIONS.SCHEDULE_MANAGE },
      { to: ROUTES.PAYMENT_TYPES, label: 'Types de paiement', icon: 'paymentTypes', permission: PERMISSIONS.PAYMENT_TYPE_MANAGE },
      { to: ROUTES.PROFILE, label: 'Mon profil', icon: 'profile', permission: PERMISSIONS.PROFILE_READ },
    ],
  },
];

function visibleSections(sections, isVisible) {
  return sections
    .map((section) => ({ ...section, items: section.items.filter(isVisible) }))
    .filter((section) => section.items.length > 0);
}

function NavItems({ items, onNavigate }) {
  return items.map((item) => (
    <NavLink
      key={item.to}
      to={item.to}
      end={item.to === '/admin/dashboard'}
      onClick={onNavigate}
      className={({ isActive }) => `sidebar-link${isActive ? ' is-active' : ''}`}
    >
      <AppIcon name={item.icon} size={17} />
      <span>{item.label}</span>
    </NavLink>
  ));
}

export default function Sidebar() {
  const { user } = useAuth();
  const { has } = usePermissions();
  const { activeParish, isIntervening } = useTenant();
  const { sidebarOpen, setSidebarOpen } = useUIStore();

  const isPlatformUser = user?.isGlobal === true;
  const canSee = (item) => has(item.permission);

  let sections = [];
  if (!isPlatformUser) {
    sections = visibleSections(parishSections, canSee);
  } else if (isIntervening) {
    // En intervention, la paroisse ouverte passe devant les écrans de la plateforme.
    sections = [
      ...visibleSections(parishSections, (item) => canSee(item) && !item.parishOnly),
      ...visibleSections(platformSections, canSee)
        .map((section) => ({ ...section, label: `Plateforme · ${section.label}` })),
    ];
  } else {
    sections = visibleSections(platformSections, canSee);
  }

  const close = () => setSidebarOpen(false);
  const parishLabel = isIntervening && activeParish?.name
    ? activeParish.name
    : (activeParish?.name || 'Paroisse');
  const modeLabel = isIntervening
    ? parishLabel
    : isPlatformUser
      ? 'Espace plateforme'
      : parishLabel;

  return (
    <>
      <button
        type="button"
        className={`sidebar-overlay${sidebarOpen ? ' is-open' : ''}`}
        onClick={close}
        aria-label="Fermer le menu"
      />
      <aside className={`sidebar${sidebarOpen ? ' is-open' : ''}`} aria-label="Navigation principale">
        <div className="sidebar-brand">
          <div className="sidebar-brand-main">
            <BrandLogo size={36} className="sidebar-brand-logo" alt="" tone="clair" />
            <div className="sidebar-brand-text">
              <div className="sidebar-brand-title">Missanye</div>
              <div className="sidebar-brand-meta">
                <span className="sidebar-brand-mode" title={modeLabel}>{modeLabel}</span>
              </div>
              <div className="sidebar-brand-tags">
                {isIntervening ? (
                  <span className="sidebar-mode-badge sidebar-mode-badge--intervene">Intervention</span>
                ) : (
                  <span className="sidebar-brand-role">{user ? formatRole(user.role) : ''}</span>
                )}
              </div>
            </div>
          </div>
          <button type="button" className="sidebar-close" onClick={close} aria-label="Fermer le menu">
            <AppIcon name="close" size={18} />
          </button>
        </div>

        <nav className="sidebar-nav">
          {sections.map((section) => (
            <div className="sidebar-section" key={section.label}>
              <p className="sidebar-section-label">{section.label}</p>
              <NavItems items={section.items} onNavigate={close} />
            </div>
          ))}
        </nav>

        <div className="sidebar-footer">
          <span className="sidebar-footer-note">Missanye · Togo</span>
        </div>
      </aside>
    </>
  );
}
