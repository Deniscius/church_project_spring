import { apiClient } from './http/apiClient';
export const collectionRequest = (parish, path = '', method = 'GET', body, parse = 'json') => apiClient(
  `/paroisses/${parish}/quetes${path}`,
  { method, ...(body === undefined ? {} : { body: JSON.stringify(body) }) },
  { auth: true, parse }
);
