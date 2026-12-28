import React from 'react';
import { useLocation } from 'react-router-dom';
import BackButton from './BackButton';

const parentRoutes = [
  [/^\/admin\/demandes\/[^/]+(?:\/modifier)?$/, '/admin/demandes'],
  [/^\/admin\/paiements\/[^/]+$/, '/admin/paiements'],
  [/^\/admin\/factures\/[^/]+$/, '/admin/factures'],
  [/^\/admin\/horaires\/(?:nouveau|[^/]+\/modifier)$/, '/admin/horaires'],
  [/^\/admin\/types-demandes\/(?:nouveau|[^/]+\/modifier)$/, '/admin/types-demandes'],
  [/^\/admin\/forfaits\/(?:nouveau|[^/]+\/modifier)$/, '/admin/types-demandes'],
  [/^\/admin\/equipe\/(?:nouveau|[^/]+\/modifier)$/, '/admin/equipe'],
  [/^\/admin\/paroisses\/[^/]+$/, '/admin/paroisses'],
  [/^\/admin\/inscriptions-paroisse\/[^/]+$/, '/admin/inscriptions-paroisse'],
  [/^\/admin\/utilisateurs\/(?:nouveau|[^/]+\/modifier)$/, '/admin/utilisateurs'],
  [/^\/suivi\/resultat$/, '/suivi'],
  [/^\/demande\/recapitulatif$/, '/demande'],
  [/^\/(?:facture|paiement)\/[^/]+$/, '/suivi'],
];

/** Nom de la page où l’on revient. */
const parentNames = {
  '/admin/demandes': 'Demandes',
  '/admin/paiements': 'Paiements',
  '/admin/factures': 'Factures',
  '/admin/horaires': 'Horaires',
  '/admin/types-demandes': 'Messes et tarifs',
  '/admin/equipe': 'Équipe',
  '/admin/paroisses': 'Paroisses',
  '/admin/inscriptions-paroisse': 'Inscriptions',
  '/admin/utilisateurs': 'Utilisateurs',
};

function inferBackRoute(pathname) {
  return parentRoutes.find(([pattern]) => pattern.test(pathname))?.[1] || null;
}

export default function PageHeader({
  title,
  subtitle,
  actions = null,
  backTo,
  backLabel,
  /** 2 quand la page a déjà son titre principal (étapes d’un formulaire). */
  level = 1,
}) {
  const Heading = level === 2 ? 'h2' : 'h1';
  const { pathname } = useLocation();
  const resolvedBackTo = backTo === false ? null : (backTo || inferBackRoute(pathname));

  return (
    <div className="page-header">
      <div className="page-header-content">
        {resolvedBackTo ? <BackButton to={resolvedBackTo} label={backLabel || parentNames[resolvedBackTo] || 'Retour'} /> : null}
        <div>
          <Heading className="page-title">{title}</Heading>
          {subtitle ? <p className="page-subtitle">{subtitle}</p> : null}
        </div>
      </div>
      {actions ? <div className="page-header-actions">{actions}</div> : null}
    </div>
  );
}
