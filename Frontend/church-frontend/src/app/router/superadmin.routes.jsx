import React, { Suspense, lazy } from 'react';
import { Navigate, Outlet, Route } from 'react-router-dom';
import ProtectedGuard from '../guards/ProtectedGuard';
import PermissionGuard from '../guards/PermissionGuard';
import PlatformStaffGuard from '../guards/PlatformStaffGuard';
import SuperAdminLayout from '../../layouts/SuperAdminLayout';
import { PERMISSIONS } from '../../constants/roles';
import { ROUTES } from '../../constants/routes';
import PageSuspenseFallback from '../../components/ui/PageSuspenseFallback';

const PlatformHomePage = lazy(() => import('../../pages/superadmin/home/PlatformHomePage'));
const ParishesPage = lazy(() => import('../../pages/superadmin/parishes/ParishesPage'));
const ParishPage = lazy(() => import('../../pages/superadmin/parishes/ParishPage'));
const ParishFormPage = lazy(() => import('../../pages/superadmin/parishes/ParishFormPage'));
const UsersPage = lazy(() => import('../../pages/superadmin/users/UsersPage'));
const NominationPage = lazy(() => import('../../pages/superadmin/users/NominationPage'));
const UserPage = lazy(() => import('../../pages/superadmin/users/UserPage'));
const DeaneriesPage = lazy(() => import('../../pages/superadmin/deaneries/DeaneriesPage'));
const PaymentTypesPage = lazy(() => import('../../pages/superadmin/payment-types/PaymentTypesPage'));
const InscriptionsPage = lazy(() => import('../../pages/superadmin/inscriptions/InscriptionsPage'));
const InscriptionPage = lazy(() => import('../../pages/superadmin/inscriptions/InscriptionPage'));
const ReversementsPage = lazy(() => import('../../pages/superadmin/comptabilite/ReversementsPage'));
const PaymentsToCheckPage = lazy(() => import('../../pages/superadmin/comptabilite/PaymentsToCheckPage'));
const GainsPage = lazy(() => import('../../pages/superadmin/comptabilite/GainsPage'));
const AbonnementsPage = lazy(() => import('../../pages/superadmin/comptabilite/AbonnementsPage'));
const CatalogueModelePage = lazy(() => import('../../pages/superadmin/comptabilite/CatalogueModelePage'));
const PlatformDemandesPage = lazy(() => import('../../pages/superadmin/comptabilite/PlatformDemandesPage'));
const SaasPricingPage = lazy(() => import('../../pages/superadmin/settings/SaasPricingPage'));
const AdministrativeAuditPage = lazy(() => import('../../pages/superadmin/audit/AdministrativeAuditPage'));
const MonitoringPage = lazy(() => import('../../pages/superadmin/monitoring/MonitoringPage'));

function LazyOutlet() {
  return (
    <Suspense fallback={<PageSuspenseFallback />}>
      <Outlet />
    </Suspense>
  );
}

export function SuperAdminRoutes() {
  return (
    <Route element={<ProtectedGuard />}>
      <Route element={<PlatformStaffGuard />}>
        <Route element={<SuperAdminLayout />}>
          <Route element={<LazyOutlet />}>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.PARISH_REGISTRATION_READ]} />}>
              <Route path={ROUTES.PARISH_INSCRIPTIONS} element={<InscriptionsPage />} />
              <Route path={ROUTES.PARISH_INSCRIPTION} element={<InscriptionPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.FINANCE_READ]} />}>
              <Route path={ROUTES.EARNINGS} element={<GainsPage />} />
              <Route path={ROUTES.REVERSEMENTS} element={<ReversementsPage />} />
              <Route path={ROUTES.PAYMENTS_TO_CHECK} element={<PaymentsToCheckPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.SUBSCRIPTION_READ]} />}>
              <Route path={ROUTES.SUBSCRIPTIONS} element={<AbonnementsPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.SCHEDULE_MANAGE]} />}>
              <Route path={ROUTES.CATALOGUE_MODELE} element={<CatalogueModelePage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.DEMAND_AUDIT]} />}>
              <Route path={ROUTES.PLATFORM_DEMANDES} element={<PlatformDemandesPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.ADMINISTRATIVE_AUDIT_READ]} />}>
              <Route path={ROUTES.ADMINISTRATIVE_AUDIT} element={<AdministrativeAuditPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.SYSTEM_ADMIN]} />}>
              <Route path={ROUTES.MONITORING} element={<MonitoringPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.SAAS_PLAN_READ]} />}>
              <Route path={ROUTES.SAAS_PRICING} element={<SaasPricingPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.PARISH_READ]} />}>
              <Route path={ROUTES.PLATFORM_HOME} element={<PlatformHomePage />} />
              <Route path={ROUTES.PARISHES} element={<ParishesPage />} />
              <Route path={ROUTES.PARISH_DETAILS} element={<ParishPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.PARISH_MANAGE]} />}>
              <Route path={ROUTES.PARISH_CREATE} element={<ParishFormPage />} />
              <Route path={ROUTES.PARISH_EDIT} element={<ParishFormPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.PARISH_ACCESS_MANAGE]} />}>
              <Route path={ROUTES.USER_NOMINATE} element={<NominationPage />} />
              <Route path={ROUTES.PARISH_ACCESS} element={<Navigate to={ROUTES.USERS} replace />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.DEANERY_MANAGE]} />}>
              <Route path={ROUTES.DEANERIES} element={<DeaneriesPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.PAYMENT_TYPE_MANAGE]} />}>
              <Route path={ROUTES.PAYMENT_TYPES} element={<PaymentTypesPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.USER_MANAGE]} />}>
              <Route path={ROUTES.USERS} element={<UsersPage />} />
              <Route path={ROUTES.USER_CREATE} element={<UserPage />} />
              <Route path={ROUTES.USER_EDIT} element={<UserPage />} />
            </Route>
          </Route>
        </Route>
      </Route>
    </Route>
  );
}
