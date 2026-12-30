import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { caisseService } from '../../services/caisse.service';

/** Caisses ouvertes, caisses à recevoir et caisses déjà remises. */
export function useCaisse(parishId, page = 0) {
  return useQuery({
    queryKey: ['caisse', parishId, 'clotures', page],
    queryFn: ({ signal }) => caisseService.page(parishId, { page, signal }),
    enabled: Boolean(parishId),
    placeholderData: keepPreviousData,
  });
}

/** Une action de caisse ; l’écran est relu même après un refus, car le total a pu changer. */
export function useCaisseAction(parishId) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (action) => action(),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['caisse', parishId] }),
  });
}
