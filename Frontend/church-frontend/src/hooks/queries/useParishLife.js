import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { lifeRequest } from '../../services/parishLife.service';

const KEY = 'parish-life';

export function useLife(parishId, path, options = {}) {
  return useQuery({ queryKey: [KEY, parishId, path], queryFn: () => lifeRequest(parishId, path), enabled: Boolean(parishId), ...options });
}

/** variables : [chemin, méthode, contenu]. Une salle prise dans un programme change aussi les autres. */
export function useLifeSave(parishId) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (request) => lifeRequest(parishId, ...request),
    onSuccess: () => Promise.all([[KEY, parishId], ['pastoral', parishId], ['liturgy', parishId]].map((queryKey) => queryClient.invalidateQueries({ queryKey }))),
  });
}
