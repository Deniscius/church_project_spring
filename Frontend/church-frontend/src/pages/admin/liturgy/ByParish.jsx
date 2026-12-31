import React from 'react';
import { Navigate } from 'react-router-dom';
import { ROUTES } from '../../../constants/routes';
import { useTenant } from '../../../hooks/useTenant';

/**
 * Le suivi des équipes s’ouvre paroisse par paroisse : sans lui, l’ancien écran, ou l’accueil s’il n’y en avait pas.
 * À retirer, avec le dossier « classic », quand toutes les paroisses l’auront.
 */
export default function ByParish({ open, closed }) {
  const { activeParish } = useTenant();
  const Page = activeParish?.liturgyFollowUp ? open : closed;
  return Page ? <Page /> : <Navigate to={ROUTES.DASHBOARD} replace />;
}
