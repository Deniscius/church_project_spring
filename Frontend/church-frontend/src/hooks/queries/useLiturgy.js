import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { liturgyRequest } from '../../services/liturgy.service';

/** Célébrations, équipes, personnes et absences d’une période. */
export function useLiturgy(parishId, from, to) {
  return useQuery({
    queryKey: ['liturgy', parishId, from, to],
    queryFn: () => liturgyRequest(parishId, `?from=${from}&to=${to}`),
    enabled: Boolean(parishId && from && to),
    placeholderData: keepPreviousData,
    refetchInterval: 60_000,
  });
}

/** Une ou plusieurs écritures à la suite : [chemin, méthode, contenu]. */
export function useLiturgySave(parishId, options = {}) {
  const queryClient = useQueryClient();
  return useMutation({
    ...options,
    mutationFn: async (calls) => {
      let result;
      for (const [path, method, body] of calls) result = await liturgyRequest(parishId, path, method, body);
      return result;
    },
    onSuccess: async (...args) => {
      await queryClient.invalidateQueries({ queryKey: ['liturgy', parishId] });
      options.onSuccess?.(...args);
    },
    // Une étape a pu passer avant l’échec de la suivante : relire l’état réel.
    onError: () => queryClient.invalidateQueries({ queryKey: ['liturgy', parishId] }),
  });
}
