import React from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../../hooks/useAuth';
import { useTenant } from '../../hooks/useTenant';
import { ROUTES } from '../../constants/routes';

/** Rappelle à l’équipe de la plateforme qu’elle modifie une paroisse, ou le modèle des nouvelles paroisses. */
export default function TenantInterventionBanner() {
  const navigate = useNavigate();
  const { user } = useAuth();
  const { activeParish } = useTenant();
  if (!activeParish || user?.isGlobal !== true) return null;

  const isModel = activeParish.isSystem === true;
  // La page de la plateforme referme elle-même la paroisse en s’ouvrant.
  const exit = () => navigate(isModel ? ROUTES.CATALOGUE_MODELE : ROUTES.PLATFORM_HOME);

  return (
    <aside className="tenant-intervention-banner" role="status">
      <div>
        <strong>{isModel ? 'Vous réglez le modèle des nouvelles paroisses' : `Vous êtes dans l’espace de ${activeParish.name}`}</strong>
        <p>{isModel ? 'Les paroisses déjà en service ne changent pas.' : 'Ce que vous faites ici modifie cette paroisse.'}</p>
      </div>
      <button type="button" className="btn btn-secondary" onClick={exit}>{isModel ? 'Quitter le modèle' : 'Quitter cette paroisse'}</button>
    </aside>
  );
}
