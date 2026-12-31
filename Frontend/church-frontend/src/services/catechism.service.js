import { apiClient } from './http/apiClient';

/** Catéchèse de la paroisse : groupes, inscrits, appel et sacrements. */
export const catechismRequest = (parish, path, method = 'GET', body) => apiClient(
  `/paroisses/${parish}/catechese${path}`, { method, ...(body === undefined ? {} : { body: JSON.stringify(body) }) }, { auth: true },
);
