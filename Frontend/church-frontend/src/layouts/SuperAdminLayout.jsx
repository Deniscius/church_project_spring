import React, { useEffect } from 'react';
import { useTenant } from '../hooks/useTenant';
import AdminLayout from './AdminLayout';

/** Pages de la plateforme : y venir, c’est quitter la paroisse que l’on aidait. */
export default function SuperAdminLayout() {
  const { loading, setActiveParish } = useTenant();
  useEffect(() => {
    if (!loading) setActiveParish(null);
  }, [loading, setActiveParish]);
  return <AdminLayout />;
}
