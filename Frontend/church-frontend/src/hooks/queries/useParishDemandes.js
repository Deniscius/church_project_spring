import { useQuery, useQueryClient, keepPreviousData } from '@tanstack/react-query';
import { requestService } from '../../services/request.service';

export const parishDemandeKeys = {
  all: (parishId) => ['demandes', 'paroisse', parishId],
  liste: (parishId, filters) => [...parishDemandeKeys.all(parishId), 'liste', filters],
  stats: (parishId) => [...parishDemandeKeys.all(parishId), 'stats'],
};

/** Une page d’une liste de demandes ; le serveur filtre, trie et compte. */
export function useParishListe(parishId, filters) {
  return useQuery({
    queryKey: parishDemandeKeys.liste(parishId, filters),
    queryFn: ({ signal }) => requestService.getListe(parishId, { ...filters, signal }),
    enabled: Boolean(parishId),
    staleTime: 30_000,
    placeholderData: keepPreviousData,
  });
}

export function useParishDemandeStats(parishId) {
  return useQuery({
    queryKey: parishDemandeKeys.stats(parishId),
    queryFn: ({ signal }) => requestService.getParishStats(parishId, { signal }),
    enabled: Boolean(parishId),
    staleTime: 2 * 60_000,
  });
}

export function useInvalidateParishDemandes() {
  const queryClient = useQueryClient();
  return (parishId) => queryClient.invalidateQueries({ queryKey: parishDemandeKeys.all(parishId) });
}
