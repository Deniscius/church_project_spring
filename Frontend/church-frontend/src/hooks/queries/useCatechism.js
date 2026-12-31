import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { catechismRequest } from '../../services/catechism.service';

const KEY = 'catechism';

export function useCatechism(parishId, path, options = {}) {
  return useQuery({ queryKey: [KEY, parishId, path], queryFn: () => catechismRequest(parishId, path), enabled: Boolean(parishId), ...options });
}

/** variables : [chemin, méthode, contenu]. L’horaire d’un groupe paraît aussi dans l’agenda. */
export function useCatechismSave(parishId) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (request) => catechismRequest(parishId, ...request),
    onSuccess: () => Promise.all([[KEY, parishId], ['parish-life', parishId]].map((queryKey) => queryClient.invalidateQueries({ queryKey }))),
  });
}
