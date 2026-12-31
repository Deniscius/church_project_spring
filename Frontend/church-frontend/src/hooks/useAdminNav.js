import { useMemo } from 'react';
import { adminNav } from '../components/admin/adminNav';
import { PERMISSIONS } from '../constants/roles';
import { useAuth } from './useAuth';
import { usePermissions } from './usePermissions';
import { useTenant } from './useTenant';
import { useParishDemandeStats } from './queries/useParishDemandes';

/** Menu de la personne connectée, avec le nombre de demandes à traiter. */
export function useAdminNav() {
  const { user } = useAuth();
  const { has } = usePermissions();
  const { activeParish, isIntervening } = useTenant();
  const isPlatformUser = user?.isGlobal === true;
  const inParish = !isPlatformUser || isIntervening;
  const { data: stats } = useParishDemandeStats(
    inParish && has(PERMISSIONS.DEMAND_READ) ? activeParish?.id : null
  );
  const role = user?.role;
  const nav = useMemo(
    () => adminNav({ has, role, isPlatformUser, isIntervening, parish: activeParish }),
    [has, role, isPlatformUser, isIntervening, activeParish]
  );
  return {
    ...nav,
    toHandle: stats?.aTraiter ?? 0,
    placeName: inParish ? (activeParish?.name || 'Paroisse') : 'Espace plateforme',
  };
}
