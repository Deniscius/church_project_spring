import React from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../../hooks/useAuth';
import { useTenant } from '../../hooks/useTenant';
import { ROUTES } from '../../constants/routes';

/**
 * Bandeau visible en mode intervention plateforme (Super Admin / Comptable).
 * Rappelle que l’on n’est pas l’équipe de la paroisse, mais un contrôle / audit.
 */
export default function TenantInterventionBanner() {
  const navigate = useNavigate();
  const { user } = useAuth();
  const { activeParish, setActiveParish, isIntervening } = useTenant();

  const isPlatformStaff = user?.isGlobal === true
    && (user?.role === 'SUPER_ADMIN' || user?.role === 'COMPTABLE');

  if (!isIntervening || !isPlatformStaff) {
    return null;
  }

  const isComptable = user?.role === 'COMPTABLE';
  const exitTo = isComptable ? ROUTES.PLATFORM_DEMANDES : ROUTES.PARISHES;

  const exit = () => {
    setActiveParish(null);
    navigate(exitTo);
  };

  return (
    <aside className="tenant-intervention-banner" role="status">
      <div>
        <strong>Vous êtes dans l’espace de {activeParish?.name}</strong>
        <p>Ce que vous faites ici modifie cette paroisse.</p>
      </div>
      <button type="button" className="btn btn-secondary" onClick={exit}>Quitter cette paroisse</button>
    </aside>
  );
}
