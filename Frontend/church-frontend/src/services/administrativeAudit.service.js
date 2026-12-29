import { apiClient } from './http/apiClient';

export const administrativeAuditService = {
  search: (filters) => apiClient(`/administrative-audit/search?${new URLSearchParams(filters)}`, {}, { auth: true }),
  parishHistory: (parishId, filters) => apiClient(`/administrative-audit/paroisses/${parishId}?${new URLSearchParams(filters)}`, {}, { auth: true }),
  exportCsv: (filters) => apiClient(`/administrative-audit/export?${new URLSearchParams(filters)}`, {}, { auth: true, parse: 'blob' }),
  listRecent: () => apiClient('/administrative-audit', {}, { auth: true }),
};
