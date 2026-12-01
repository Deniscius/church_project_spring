import { apiClient } from './http/apiClient';
export const pastoralRequest = (parish, path = '', method = 'GET', body) => apiClient(
  `/paroisses/${parish}/pastorale${path}`, { method, ...(body === undefined ? {} : { body: body instanceof FormData ? body : JSON.stringify(body) }) }, { auth: true }
);
