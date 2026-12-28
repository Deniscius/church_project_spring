import { apiClient } from './http/apiClient';

const API_BASE = '/admin/users';
const PROFILE_BASE = '/admin/profile';

/**
 * Service CRUD pour la gestion des utilisateurs (Admin)
 * Endpoints conventionnels RESTful
 */
export const userService = {
  /**
   * Crée un nouvel utilisateur
   * POST /admin/users
   */
  create: (userData) =>
    apiClient(API_BASE, 
      { method: 'POST', body: JSON.stringify(userData) }, 
      { auth: true }
    ),

  /**
   * Récupère tous les utilisateurs actifs
   * GET /admin/users
   */
  getAll: () =>
    apiClient(API_BASE, {}, { auth: true }),

  /**
   * Récupère un utilisateur spécifique par son ID
   * GET /admin/users/{userId}
   */
  getById: (userId) =>
    apiClient(`${API_BASE}/${userId}`, {}, { auth: true }),

  /**
   * Met à jour un utilisateur
   * PUT /admin/users/{userId}
   */
  update: (userId, userData) =>
    apiClient(`${API_BASE}/${userId}`, 
      { method: 'PUT', body: JSON.stringify(userData) }, 
      { auth: true }
    ),

  /**
   * Supprime (soft delete) un utilisateur
   * DELETE /admin/users/{userId}
   */
  delete: (userId) =>
    apiClient(`${API_BASE}/${userId}`, 
      { method: 'DELETE' }, 
      { auth: true }
    ),

  /**
   * Assigne une paroisse à un utilisateur
   * POST /admin/users/{userId}/paroisses
   */
  assignParoisse: (userId, paroisseData) =>
    apiClient(`${API_BASE}/${userId}/paroisses`, 
      { method: 'POST', body: JSON.stringify(paroisseData) }, 
      { auth: true }
    ),

  /**
   * Révoque l'accès à une paroisse
   * DELETE /admin/users/{userId}/paroisses/{paroisseId}
   */
  revokeParoisseAccess: (userId, paroisseId) =>
    apiClient(`${API_BASE}/${userId}/paroisses/${paroisseId}`, 
      { method: 'DELETE' }, 
      { auth: true }
    ),

  /** Nomme la personne dans une autre paroisse ; l'ancien accès s'arrête aussitôt (plateforme). */
  nominate: (userId, { paroisseId, role }) =>
    apiClient(`${API_BASE}/${userId}/nomination`, { method: 'POST', body: JSON.stringify({ paroisseId, role }) }, { auth: true }),

  /** Paroisses où la personne a servi, la plus récente d'abord (plateforme). */
  getAffectations: (userId) => apiClient(`${API_BASE}/${userId}/affectations`, {}, { auth: true }),

  /** Personnes qui ont quitté la paroisse. */
  getFormerMembers: (paroisseId) => apiClient(`${API_BASE}/paroisse/${paroisseId}/anciens`, {}, { auth: true }),

  /**
   * Récupère les paroisses d'un utilisateur
   * GET /admin/users/{userId}/paroisses
   */
  getUserParoisses: (userId) =>
    apiClient(`${API_BASE}/${userId}/paroisses`, {}, { auth: true }),

  /**
   * Récupère les utilisateurs d'une paroisse
   * GET /admin/users/paroisse/{paroisseId}
   */
  getUsersByParoisse: (paroisseId) =>
    apiClient(`${API_BASE}/paroisse/${paroisseId}`, {}, { auth: true }),
};

/**
 * Libre-service du compte connecté. Le serveur déduit la cible du jeton :
 * ces appels ne peuvent jamais toucher un autre utilisateur.
 */
export const profileService = {
  get: () => apiClient(PROFILE_BASE, {}, { auth: true }),

  update: ({ nom, prenom, email, telephone }) =>
    apiClient(
      PROFILE_BASE,
      { method: 'PUT', body: JSON.stringify({ nom, prenom, email, telephone }) },
      { auth: true }
    ),

  /** Envoie un code à la nouvelle adresse, puis l’enregistre quand le code est recopié. */
  sendEmailCode: (email) => apiClient(`${PROFILE_BASE}/email`, { method: 'POST', body: JSON.stringify({ email }) }, { auth: true }),
  confirmEmail: (code) => apiClient(`${PROFILE_BASE}/email/confirm`, { method: 'POST', body: JSON.stringify({ code }) }, { auth: true }),

  changePassword: ({ currentPassword, newPassword }) =>
    apiClient(
      `${PROFILE_BASE}/password`,
      { method: 'PUT', body: JSON.stringify({ currentPassword, newPassword }) },
      { auth: true }
    ),
};
