import { apiClient } from './http/apiClient';

const payload = (method, body) => ({ method, ...(body === undefined ? {} : { body: body instanceof FormData ? body : JSON.stringify(body) }) });

/** Groupes, programmes, agenda et bilan de la paroisse. */
export const lifeRequest = (parish, path, method = 'GET', body) => apiClient(`/paroisses/${parish}/vie${path}`, payload(method, body), { auth: true });

/** Programme d’un groupe, ouvert par son responsable avec son lien : jamais dans l’adresse. */
export const leaderRequest = (link, path = '', method = 'GET', body) => apiClient(
  `/programmes-groupes${path}`, { ...payload(method, body), headers: { 'X-Lien-Programme': link } }, { credentials: 'omit' },
);
