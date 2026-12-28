import { apiClient } from './http/apiClient';

const json = (method, body) => ({ method, ...(body ? { body: JSON.stringify(body) } : {}) });

export const monitoringService = {
  overview: (hours) => apiClient(`/monitoring?hours=${hours}`, {}, { auth: true }),
  incidents: (filters) => apiClient(`/monitoring/incidents?${new URLSearchParams(filters)}`, {}, { auth: true }),
  resolve: (id) => apiClient(`/monitoring/incidents/${encodeURIComponent(id)}/resolve`, json('POST'), { auth: true, parse: false }),
  reportBrowserError: (report) => apiClient('/monitoring/browser-errors', { ...json('POST', report), keepalive: true }, { parse: false, credentials: 'omit' }),
};
