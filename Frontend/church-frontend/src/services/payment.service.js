import { apiClient } from './http/apiClient';

export const paymentService = {
  getAll: () => apiClient('/details-paiement', {}, { auth: true }),

  getById: (publicId) => apiClient(`/details-paiement/${publicId}`, {}, { auth: true }),

  /** Paiements dérivés des demandes de la paroisse (champs fusionnés sur la demande). */
  listRowsForParish: (paroissePublicId) =>
    apiClient(`/demandes/paroisse/${paroissePublicId}`, {}, { auth: true }),

  /** Part de la plateforme pour un mois « 2026-12 ». */
  platformEarnings: (mois) => apiClient(`/comptabilite/gains?mois=${encodeURIComponent(mois)}`, {}, { auth: true }),

  /** Total par moyen de paiement, frais compris, avant d’envoyer la demande (public). */
  feesForAmount: (montant) => apiClient(`/paiements/frais?montant=${encodeURIComponent(montant)}`),

  /** Devis des frais SasPay pour un code de suivi (public). */
  quoteByTrackingCode: (codeSuivie) =>
    apiClient(`/paiements/quote/${encodeURIComponent(codeSuivie)}`),

  /** Crée / reprend une session SasPay et renvoie paymentUrl (public). */
  checkoutByTrackingCode: (codeSuivie, email) =>
    apiClient(`/paiements/checkout/${encodeURIComponent(codeSuivie)}`, {
      method: 'POST',
      body: JSON.stringify({ email: email?.trim() || undefined }),
    }),

  /**
   * Retour navigateur SasPay : résout le jeton opaque et réconcilie via GET transaction.
   * body: { token, providerTransactionId? }
   */
  resolveReturn: (body) =>
    apiClient('/paiements/retour/resoudre', {
      method: 'POST',
      body: JSON.stringify(body || {}),
    }),

  /** Synchronise le statut local avec SasPay pour un code de suivi. */
  reconcileByTrackingCode: (codeSuivie) =>
    apiClient(`/paiements/reconcile/${encodeURIComponent(codeSuivie)}`, {
      method: 'POST',
    }),

  /** Encaissement espèces au secrétariat — hors solde de reversement. */
  encaisserCaisse: (demandePublicId) =>
    apiClient(`/details-paiement/caisse/${demandePublicId}`, { method: 'POST' }, { auth: true }),

  /** Journal de caisse locale de la paroisse. */
  resumeCaisse: (paroissePublicId) =>
    apiClient(`/details-paiement/caisse/paroisse/${paroissePublicId}`, {}, { auth: true }),
};
