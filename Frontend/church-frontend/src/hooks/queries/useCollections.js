import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { collectionRequest } from '../../services/collections.service';
import { sortCategories } from '../../utils/collections';

const SIZE = 100;

/** Tous les comptages d’un mois, avec les catégories et l’état du mois. */
export function useCollections(parishId, month) {
  return useQuery({
    queryKey: ['collections', parishId, month],
    queryFn: async () => {
      const read = (page) => collectionRequest(parishId, `?month=${month}-01&page=${page}&size=${SIZE}`);
      const first = await read(0);
      const entries = [...first.entries];
      for (let page = 1; entries.length < first.total && page * SIZE < first.total; page += 1) {
        entries.push(...(await read(page)).entries);
      }
      return { ...first, entries, categories: sortCategories(first.categories) };
    },
    enabled: Boolean(parishId && month),
    placeholderData: keepPreviousData,
    refetchInterval: 60_000,
  });
}

export function useCollectionReport(parishId, from, to) {
  return useQuery({
    queryKey: ['collections', parishId, 'rapport', from, to],
    queryFn: () => collectionRequest(parishId, `/rapport?from=${from}&to=${to}`),
    enabled: Boolean(parishId && from && to),
    placeholderData: keepPreviousData,
  });
}

export function useCollectionSave(parishId, options = {}) {
  const queryClient = useQueryClient();
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['collections', parishId] });
  return useMutation({
    ...options,
    mutationFn: (action) => action((path, method, body) => collectionRequest(parishId, path, method, body)),
    onSuccess: async (...args) => { await refresh(); options.onSuccess?.(...args); },
    onError: refresh,
  });
}
