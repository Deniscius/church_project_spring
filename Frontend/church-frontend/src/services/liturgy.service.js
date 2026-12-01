import { apiClient } from './http/apiClient';
export function liturgyRequest(parishId, path = '', method = 'GET', body) {
  return apiClient(`/paroisses/${parishId}/liturgie${path}`, {
    method, ...(body === undefined ? {} : { body: JSON.stringify(body), headers: { 'Content-Type': 'application/json' } }),
  }, { auth: true });
}
