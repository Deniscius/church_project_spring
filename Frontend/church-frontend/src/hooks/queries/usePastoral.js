import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { pastoralRequest } from '../../services/pastoral.service';

export function usePastoral(parishId, from, to, options = {}) {
  return useQuery({
    queryKey: ['pastoral', parishId, from, to],
    queryFn: () => pastoralRequest(parishId, `?from=${from}&to=${to}`),
    enabled: Boolean(parishId && from),
    placeholderData: (previous) => previous,
    ...options,
  });
}

/** variables : [chemin, méthode, contenu] */
export function usePastoralSave(parishId, onSuccess) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (request) => pastoralRequest(parishId, ...request),
    onSuccess: async () => { await queryClient.invalidateQueries({ queryKey: ['pastoral', parishId] }); onSuccess(); },
  });
}
