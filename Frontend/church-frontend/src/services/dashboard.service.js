import { apiClient } from './http/apiClient';

export const dashboardService = {
  getCelebrationsForDay: (paroissePublicId, date, { signal } = {}) =>
    apiClient(
      `/dashboard/paroisses/${paroissePublicId}/programmations/jour/${encodeURIComponent(date)}`,
      {},
      { auth: true, signal }
    ),

  updateCelebrationSchedule: (paroissePublicId, demandeDatePublicId, horairePublicId) =>
    apiClient(
      `/dashboard/paroisses/${paroissePublicId}/programmations/${demandeDatePublicId}/horaire`,
      {
        method: 'PATCH',
        body: JSON.stringify({ horairePublicId }),
      },
      { auth: true }
    ),
};
