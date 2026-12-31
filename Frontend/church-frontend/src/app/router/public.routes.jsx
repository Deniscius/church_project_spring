import React, { Suspense, lazy } from 'react';
import { Outlet, Route } from 'react-router-dom';
import PublicLayout from '../../layouts/PublicLayout';
import PublicDemandeDraftLayout from './PublicDemandeDraftLayout';
import PageSuspenseFallback from '../../components/ui/PageSuspenseFallback';
import HomePage from '../../pages/public/HomePage';

const NewRequestPage = lazy(() => import('../../pages/public/NewRequestPage'));
const RequestRecapPage = lazy(() => import('../../pages/public/RequestRecapPage'));
const RequestConfirmationPage = lazy(() => import('../../pages/public/RequestConfirmationPage'));
const TrackingPage = lazy(() => import('../../pages/public/TrackingPage'));
const TrackingResultPage = lazy(() => import('../../pages/public/TrackingResultPage'));
const PublicInvoicePage = lazy(() => import('../../pages/public/PublicInvoicePage'));
const PublicPaymentPage = lazy(() => import('../../pages/public/PublicPaymentPage'));
const PaymentReturnPage = lazy(() => import('../../pages/public/PaymentReturnPage'));
const OffersPage = lazy(() => import('../../pages/public/OffersPage'));
const ParishRegistrationPage = lazy(() => import('../../pages/public/ParishRegistrationPage'));
const PublicSchedulesPage = lazy(() => import('../../pages/public/PublicSchedulesPage'));
const PublicParishPage = lazy(() => import('../../pages/public/PublicParishPage'));
const DesktopDownloadPage = lazy(() => import('../../pages/public/DesktopDownloadPage'));
const LeaderProgramPage = lazy(() => import('../../pages/leader/LeaderProgramPage'));
const SiteMapPage = lazy(() => import('../../pages/public/SiteMapPage'));

function LazyOutlet() {
  return (
    <Suspense fallback={<PageSuspenseFallback />}>
      <Outlet />
    </Suspense>
  );
}

export function PublicRoutes() {
  return (
    <>
    {/* Programme d’un groupe, ouvert par son responsable : sans le menu du site. */}
    <Route element={<LazyOutlet />}><Route path="/programme" element={<LeaderProgramPage />} /></Route>
    <Route element={<PublicLayout />}>
      {/* Accueil eager : LCP sans attendre un chunk lazy */}
      <Route path="/" element={<HomePage />} />
      <Route element={<LazyOutlet />}>
        <Route element={<PublicDemandeDraftLayout />}>
          <Route path="/demande" element={<NewRequestPage />} />
          <Route path="/demande/recapitulatif" element={<RequestRecapPage />} />
          <Route path="/demande/confirmation" element={<RequestConfirmationPage />} />
        </Route>
        <Route path="/suivi" element={<TrackingPage />} />
        <Route path="/suivi/resultat" element={<TrackingResultPage />} />
        <Route path="/horaires" element={<PublicSchedulesPage />} />
        <Route path="/paroisse/:parishId" element={<PublicParishPage />} />
        <Route path="/facture" element={<PublicInvoicePage />} />
        <Route path="/facture/:codeSuivie" element={<PublicInvoicePage />} />
        <Route path="/paiement" element={<PublicPaymentPage />} />
        <Route path="/paiement/retour" element={<PaymentReturnPage />} />
        <Route path="/paiement/:codeSuivie" element={<PublicPaymentPage />} />
        <Route path="/telechargement" element={<DesktopDownloadPage />} />
        <Route path="/offres" element={<OffersPage />} />
        <Route path="/inscription-paroisse" element={<ParishRegistrationPage />} />
        <Route path="/plan-du-site" element={<SiteMapPage />} />
      </Route>
    </Route>
    </>
  );
}
