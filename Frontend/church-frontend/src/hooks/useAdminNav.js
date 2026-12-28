import { useMemo } from 'react';
import { adminNav } from '../components/admin/adminNav';
import { PERMISSIONS } from '../constants/roles';
import { useAuth } from './useAuth';
import { usePermissions } from './usePermissions';
import { useTenant } from './useTenant';
import { countToHandle, useParishDemandeStats } from './queries/useParishDemandes';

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
  const nav = useMemo(() => adminNav({ has, isPlatformUser, isIntervening }), [has, isPlatformUser, isIntervening]);
  return {
    ...nav,
    toHandle: countToHandle(stats),
    placeName: inParish ? (activeParish?.name || 'Paroisse') : 'Espace plateforme',
  };
}
