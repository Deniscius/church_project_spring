import React, { Suspense, lazy } from 'react';
import { Navigate, Outlet, Route } from 'react-router-dom';
import AdminLayout from '../../layouts/AdminLayout';
import ProtectedGuard from '../guards/ProtectedGuard';
import TenantGuard from '../guards/TenantGuard';
import PermissionGuard from '../guards/PermissionGuard';
import { PERMISSIONS } from '../../constants/roles';
import { ROUTES } from '../../constants/routes';
import { usePermissions } from '../../hooks/usePermissions';
import ByParish from '../../pages/admin/liturgy/ByParish';
import PageSuspenseFallback from '../../components/ui/PageSuspenseFallback';

const LiturgyPlanningPage = lazy(() => import('../../pages/admin/liturgy/LiturgyPlanningPage'));
const LiturgyEventPage = lazy(() => import('../../pages/admin/liturgy/LiturgyEventPage'));
const NewOfficePage = lazy(() => import('../../pages/admin/liturgy/NewOfficePage'));
const ClassicLiturgyPlanningPage = lazy(() => import('../../pages/admin/liturgy/classic/LiturgyPlanningPage'));
const ClassicLiturgyEventPage = lazy(() => import('../../pages/admin/liturgy/classic/LiturgyEventPage'));
const ClergyPage = lazy(() => import('../../pages/admin/clergy/ClergyPage'));
const ClergyMemberPage = lazy(() => import('../../pages/admin/clergy/ClergyMemberPage'));
const ClergyDeparturePage = lazy(() => import('../../pages/admin/clergy/ClergyDeparturePage'));
const AgendaPage = lazy(() => import('../../pages/admin/life/AgendaPage'));
const GroupsPage = lazy(() => import('../../pages/admin/life/GroupsPage'));
const GroupProgramPage = lazy(() => import('../../pages/admin/life/GroupProgramPage'));
const CatechismPage = lazy(() => import('../../pages/admin/catechism/CatechismPage'));
const CatechismGroupPage = lazy(() => import('../../pages/admin/catechism/CatechismGroupPage'));
const CatechismPersonPage = lazy(() => import('../../pages/admin/catechism/CatechismPersonPage'));
const EnrolPage = lazy(() => import('../../pages/admin/catechism/EnrolPage'));
const NextYearPage = lazy(() => import('../../pages/admin/catechism/NextYearPage'));
const RollCallPage = lazy(() => import('../../pages/admin/catechism/RollCallPage'));
const MyGroupPage = lazy(() => import('../../pages/admin/catechism/MyGroupPage'));
const PastoralPage = lazy(() => import('../../pages/admin/pastoral/PastoralPage'));
const CollectionPage = lazy(() => import('../../pages/admin/treasury/CollectionPage'));
const CollectionFormPage = lazy(() => import('../../pages/admin/treasury/CollectionFormPage'));
const CollectionNamesPage = lazy(() => import('../../pages/admin/treasury/CollectionNamesPage'));
const CollectionsPage = lazy(() => import('../../pages/admin/treasury/CollectionsPage'));
const DashboardPage = lazy(() => import('../../pages/admin/DashboardPage'));
const DailyProgrammePage = lazy(() => import('../../pages/admin/celebrations/DailyProgrammePage'));
const RequestsPage = lazy(() => import('../../pages/admin/requests/RequestsPage'));
const CounterRequestPage = lazy(() => import('../../pages/admin/requests/CounterRequestPage'));
const RequestDetailsPage = lazy(() => import('../../pages/admin/requests/RequestDetailsPage'));
const EditRequestPage = lazy(() => import('../../pages/admin/requests/EditRequestPage'));
const CelebrationSheetPage = lazy(() => import('../../pages/admin/celebrations/CelebrationSheetPage'));
const PaymentsPage = lazy(() => import('../../pages/admin/payments/PaymentsPage'));
const PaymentDetailsPage = lazy(() => import('../../pages/admin/payments/PaymentDetailsPage'));
const InvoicesPage = lazy(() => import('../../pages/admin/invoices/InvoicesPage'));
const InvoiceDetailsPage = lazy(() => import('../../pages/admin/invoices/InvoiceDetailsPage'));
const SchedulePage = lazy(() => import('../../pages/admin/schedules/SchedulePage'));
const OffersPage = lazy(() => import('../../pages/admin/offers/OffersPage'));
const RequestTypePage = lazy(() => import('../../pages/admin/offers/RequestTypePage'));
const TariffPage = lazy(() => import('../../pages/admin/offers/TariffPage'));
const TeamMemberPage = lazy(() => import('../../pages/admin/users/TeamMemberPage'));
const SchedulesPage = lazy(() => import('../../pages/admin/schedules/SchedulesPage'));
const ProfilePage = lazy(() => import('../../pages/admin/profile/ProfilePage'));
const UsersPage = lazy(() => import('../../pages/admin/users/UsersPage'));
const ParishTreasuryPage = lazy(() => import('../../pages/admin/treasury/ParishTreasuryPage'));
const ParishHistoryPage = lazy(() => import('../../pages/admin/history/ParishHistoryPage'));
const ReceiptSettingsPage = lazy(() => import('../../pages/admin/receipt/ReceiptSettingsPage'));
const ChoirsPage = lazy(() => import('../../pages/admin/choirs/ChoirsPage'));

function LazyOutlet() {
  return (
    <Suspense fallback={<PageSuspenseFallback />}>
      <Outlet />
    </Suspense>
  );
}

/** L’accueil d’un compte est son premier travail : le catéchiste n’a pas de tableau de bord. */
function ParishHome() {
  const { has } = usePermissions();
  if (has(PERMISSIONS.DASHBOARD_VIEW)) return <DashboardPage />;
  return <Navigate to={has(PERMISSIONS.CATECHISM_TEACH) ? '/admin/appel' : ROUTES.PROFILE} replace />;
}

export function AdminRoutes() {
  return (
    <Route element={<ProtectedGuard />}>
      {/* Le libre-service du compte ne dépend d'aucune paroisse : l'équipe
          plateforme (super admin, comptable) doit y accéder aussi. */}
      <Route element={<AdminLayout />}>
        <Route element={<LazyOutlet />}>
          <Route path={ROUTES.PROFILE} element={<ProfilePage />} />
        </Route>
      </Route>
      <Route element={<TenantGuard />}>
        {/* Saisie au secrétariat : plein écran, sans menu, une personne attend. */}
        <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.DEMAND_EDIT]} />}>
          <Route element={<LazyOutlet />}>
            <Route path={ROUTES.REQUEST_CREATE} element={<CounterRequestPage />} />
            <Route path={ROUTES.REQUEST_EDIT} element={<EditRequestPage />} />
          </Route>
        </Route>
        <Route element={<AdminLayout />}>
          <Route element={<LazyOutlet />}>
            <Route path={ROUTES.DASHBOARD} element={<ParishHome />} />
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.CATECHISM_MANAGE]} />}>
              <Route path="/admin/catechese" element={<ByParish feature="catechism" open={CatechismPage} />} />
              <Route path="/admin/catechese/inscrire" element={<ByParish feature="catechism" open={EnrolPage} />} />
              <Route path="/admin/catechese/annee-suivante" element={<ByParish feature="catechism" open={NextYearPage} />} />
              <Route path="/admin/catechese/groupe/:groupId" element={<ByParish feature="catechism" open={CatechismGroupPage} />} />
              <Route path="/admin/catechese/personne/:personId" element={<ByParish feature="catechism" open={CatechismPersonPage} />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.CATECHISM_TEACH]} />}>
              <Route path="/admin/appel" element={<ByParish feature="catechism" open={RollCallPage} />} />
              <Route path="/admin/mon-groupe" element={<ByParish feature="catechism" open={MyGroupPage} />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.AGENDA_READ]} />}>
              <Route path="/admin/agenda" element={<ByParish feature="parishLife" open={AgendaPage} />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.DEMAND_READ]} />}>
              <Route path={ROUTES.DAILY_PROGRAMME} element={<DailyProgrammePage />} />
              <Route path={ROUTES.REQUESTS} element={<RequestsPage />} />
              <Route path={ROUTES.REQUEST_DETAILS} element={<RequestDetailsPage />} />
              <Route path={ROUTES.CELEBRATION_SHEET} element={<CelebrationSheetPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.PAYMENT_READ]} />}>
              <Route path={ROUTES.PAYMENTS} element={<PaymentsPage />} />
              <Route path={ROUTES.PAYMENT_DETAILS} element={<PaymentDetailsPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.INVOICE_READ]} />}>
              <Route path={ROUTES.INVOICES} element={<InvoicesPage />} />
              <Route path={ROUTES.INVOICE_DETAILS} element={<InvoiceDetailsPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.SCHEDULE_READ]} />}>
              <Route path="/admin/liturgie" element={<ByParish open={LiturgyPlanningPage} closed={ClassicLiturgyPlanningPage} />} />
              <Route path="/admin/liturgie/:date/:eventId" element={<ByParish open={LiturgyEventPage} closed={ClassicLiturgyEventPage} />} />
              <Route path="/admin/clerge" element={<ByParish open={ClergyPage} />} />
              <Route path={ROUTES.SCHEDULES} element={<SchedulesPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.LITURGY_MANAGE]} />}>
              <Route path="/admin/liturgie/nouvel-office" element={<NewOfficePage />} />
              <Route path="/admin/clerge/ajouter" element={<ByParish open={ClergyMemberPage} />} />
              <Route path="/admin/clerge/:memberId" element={<ByParish open={ClergyMemberPage} />} />
              <Route path="/admin/clerge/:memberId/nomination" element={<ByParish open={ClergyDeparturePage} />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.SCHEDULE_MANAGE]} />}>
              <Route path={ROUTES.SCHEDULE_CREATE} element={<SchedulePage />} />
              <Route path={ROUTES.SCHEDULE_EDIT} element={<SchedulePage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.REQUEST_TYPE_READ]} />}>
              <Route path={ROUTES.REQUEST_TYPES} element={<OffersPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.REQUEST_TYPE_MANAGE]} />}>
              <Route path={ROUTES.REQUEST_TYPE_CREATE} element={<RequestTypePage />} />
              <Route path={ROUTES.REQUEST_TYPE_EDIT} element={<RequestTypePage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.PRICING_READ]} />}>
              <Route path={ROUTES.PRICING} element={<Navigate to={ROUTES.REQUEST_TYPES} replace />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.PRICING_MANAGE]} />}>
              <Route path={ROUTES.PRICING_CREATE} element={<TariffPage />} />
              <Route path={ROUTES.PRICING_EDIT} element={<TariffPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.USER_MANAGE]} />}>
              <Route path={ROUTES.TEAM} element={<UsersPage />} />
              <Route path={ROUTES.TEAM_CREATE} element={<TeamMemberPage />} />
              <Route path={ROUTES.TEAM_EDIT} element={<TeamMemberPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.CHOIR_READ]} />}>
              <Route path={ROUTES.CHOIRS} element={<ChoirsPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.PASTORAL_READ]} />}>
              <Route path="/admin/pastorale" element={<PastoralPage />} />
              <Route path="/admin/groupes" element={<ByParish feature="parishLife" open={GroupsPage} />} />
              <Route path="/admin/groupes/programme/:groupId" element={<ByParish feature="parishLife" open={GroupProgramPage} />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.COLLECTION_READ]} />}>
              <Route path="/admin/quetes" element={<CollectionsPage />} />
              <Route path="/admin/quetes/:month/:id" element={<CollectionPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.COLLECTION_WRITE]} />}>
              <Route path="/admin/quetes/noms" element={<CollectionNamesPage />} />
              <Route path="/admin/quetes/nouveau" element={<CollectionFormPage />} />
              <Route path="/admin/quetes/:month/:id/modifier" element={<CollectionFormPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.TREASURY_READ]} />}>
              <Route path={ROUTES.TREASURY} element={<ParishTreasuryPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.PARISH_HISTORY_READ]} />}>
              <Route path={ROUTES.PARISH_HISTORY} element={<ParishHistoryPage />} />
            </Route>
            <Route element={<PermissionGuard requiredPermissions={[PERMISSIONS.RECEIPT_MANAGE]} />}>
              <Route path={ROUTES.RECEIPT} element={<ReceiptSettingsPage />} />
            </Route>
          </Route>
        </Route>
      </Route>
    </Route>
  );
}
