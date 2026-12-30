import React from 'react';
import { Outlet } from 'react-router-dom';
import Sidebar from '../components/admin/Sidebar';
import { MobileHeader, MobileTabs } from '../components/admin/MobileBars';
import EmailNotice from '../components/admin/EmailNotice';
import InternNotice from '../components/admin/InternNotice';
import SubscriptionBanner from '../components/admin/SubscriptionBanner';
import TenantInterventionBanner from '../components/admin/TenantInterventionBanner';
import ParishChangesProvider from '../components/admin/ParishChangesProvider';
import '../styles/admin.css';

export default function AdminLayout() {
  return (
    <div className="admin-shell">
      <a className="skip-link" href="#contenu-principal-admin">
        Aller au contenu
      </a>
      <MobileHeader />
      <Sidebar />
      <main id="contenu-principal-admin" className="admin-main">
        <TenantInterventionBanner />
        <SubscriptionBanner />
        <InternNotice />
        <EmailNotice />
        <ParishChangesProvider><Outlet /></ParishChangesProvider>
      </main>
      <MobileTabs />
    </div>
  );
}
