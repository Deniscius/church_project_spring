import { apiClient } from './http/apiClient';

export const invoiceService = {
  getById: (publicId) => apiClient(`/facture/${publicId}`, {}, { auth: true }),

  getByTrackingCode: (code, options = {}) =>
    apiClient(
      `/facture/code-suivie/${encodeURIComponent(code)}`,
      {},
      { auth: false, signal: options.signal }
    ),

  /** Une page de factures et les deux totaux de la paroisse ; le serveur filtre et compte. */
  listForParish: (paroissePublicId, { payees, q, page = 0, size = 20, signal } = {}) => {
    const params = new URLSearchParams({ page, size });
    if (payees !== undefined) params.set('payees', payees);
    if (q) params.set('q', q);
    return apiClient(`/facture/paroisse/${paroissePublicId}/liste?${params}`, {}, { auth: true, signal });
  },
};
