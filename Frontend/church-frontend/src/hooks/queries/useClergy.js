import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { clergyService } from '../../services/clergy.service';

export function useClergy(parishId) {
  return useQuery({ queryKey: ['clergy', parishId], queryFn: () => clergyService.list(parishId), enabled: Boolean(parishId) });
}

/** Écriture : une nomination touche aussi les équipes et les comptes. */
export function useClergySave(parishId) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (action) => action(),
    onSettled: () => Promise.all([['clergy', parishId], ['liturgy', parishId], ['clergy-public', parishId]]
      .map((queryKey) => queryClient.invalidateQueries({ queryKey }))),
  });
}
