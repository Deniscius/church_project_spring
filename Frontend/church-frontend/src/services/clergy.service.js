import { apiClient } from './http/apiClient';

const send = (path, method, body) => apiClient(path, {
  method, ...(body === undefined ? {} : { body: JSON.stringify(body), headers: { 'Content-Type': 'application/json' } }),
}, { auth: true });

export const clergyService = {
  list: (parishId) => send(`/paroisses/${parishId}/clerge`, 'GET'),
  add: (parishId, member) => send(`/paroisses/${parishId}/clerge`, 'POST', member),
  update: (parishId, id, member) => send(`/paroisses/${parishId}/clerge/${id}`, 'PUT', member),
  depart: (parishId, id, departure) => send(`/paroisses/${parishId}/clerge/${id}/depart`, 'PUT', departure),
  remove: (parishId, id) => send(`/paroisses/${parishId}/clerge/${id}`, 'DELETE'),
  setVisible: (parishId, visible) => send(`/paroisses/${parishId}/clerge/visibilite`, 'PUT', { visible }),
  publicList: (parishId) => apiClient(`/paroisses/public/${parishId}/clerge`, {}, { quiet: true }),
};
