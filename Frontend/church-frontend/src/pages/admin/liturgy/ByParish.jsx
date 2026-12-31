import React from 'react';
import { Navigate } from 'react-router-dom';
import { ROUTES } from '../../../constants/routes';
import { useTenant } from '../../../hooks/useTenant';

/**
 * Une nouveauté s’ouvre paroisse par paroisse : sans elle, l’ancien écran, ou l’accueil s’il n’y en avait pas.
 * À retirer, avec le dossier « classic », quand toutes les paroisses auront le suivi des équipes.
 */
export default function ByParish({ open, closed, feature = 'liturgyFollowUp' }) {
  const { activeParish } = useTenant();
  const Page = activeParish?.[feature] ? open : closed;
  return Page ? <Page /> : <Navigate to={ROUTES.DASHBOARD} replace />;
}
