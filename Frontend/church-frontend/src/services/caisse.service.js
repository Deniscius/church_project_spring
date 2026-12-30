import { apiClient } from './http/apiClient';

const post = (path, body) => apiClient(`/caisse${path}`, { method: 'POST', body: JSON.stringify(body || {}) }, { auth: true });

/** Espèces du guichet : clôture par la secrétaire, réception par le comptable. */
export const caisseService = {
  page: (parishId, { page = 0, size = 20, signal } = {}) =>
    apiClient(`/caisse/paroisse/${parishId}?page=${page}&size=${size}`, {}, { auth: true, signal }),

  /** attendu : total affiché pendant le comptage ; le serveur refuse s’il a changé. */
  cloturer: (parishId, { secretaireId, attendu, compte, motif }) =>
    post(`/paroisse/${parishId}/clotures`, { secretaireId, attendu, compte, motif }),
  recevoir: (parishId, id) => post(`/paroisse/${parishId}/clotures/${id}/recevoir`),
  renvoyer: (parishId, id, motif) => post(`/paroisse/${parishId}/clotures/${id}/renvoyer`, { motif }),
  annulerEncaissement: (demandeId, motif) => post(`/demandes/${demandeId}/annuler-encaissement`, { motif }),
};
