import { useQuery, useQueryClient, keepPreviousData } from '@tanstack/react-query';
import { requestService } from '../../services/request.service';

export const parishDemandeKeys = {
  all: (parishId) => ['demandes', 'paroisse', parishId],
  page: (parishId, page, size, includeDeleted = false, search = '') => [
    ...parishDemandeKeys.all(parishId),
    'page',
    page,
    size,
    includeDeleted ? 'with-deleted' : 'active',
    search || 'no-search',
  ],
  unpaid: (parishId, page, size) => [...parishDemandeKeys.all(parishId), 'unpaid', page, size],
  stats: (parishId) => [...parishDemandeKeys.all(parishId), 'stats'],
};

/** Liste paginée — recherche serveur si un terme est fourni. */
export function useParishDemandesPage(
  parishId,
  page = 0,
  size = 20,
  includeDeleted = false,
  search = ''
) {
  const normalizedSearch = search.trim();

  return useQuery({
    queryKey: parishDemandeKeys.page(
      parishId,
      page,
      size,
      includeDeleted,
      normalizedSearch
    ),
    queryFn: ({ signal }) => normalizedSearch
      ? requestService.searchByParish(parishId, {
          query: normalizedSearch,
          page,
          size,
          includeDeleted,
          signal,
        })
      : requestService.getByParish(parishId, {
          page,
          size,
          includeDeleted,
          signal,
        }),
    enabled: Boolean(parishId),
    staleTime: 60_000,
    placeholderData: keepPreviousData,
  });
}

const ALL_PAGE_SIZE = 100;
const ALL_MAX_PAGES = 20;

/**
 * Toutes les demandes d'une paroisse, page après page. L'API ne filtre ni par
 * statut ni par paiement : filtrer la seule page affichée ferait croire qu'il
 * n'y a aucun résultat alors qu'il en existe plus loin.
 */
export function useParishDemandesAll(parishId, { enabled = true, includeDeleted = false, search = '' } = {}) {
  const query = search.trim();
  return useQuery({
    queryKey: [...parishDemandeKeys.page(parishId, 'all', ALL_PAGE_SIZE, includeDeleted, query)],
    queryFn: async ({ signal }) => {
      const content = [];
      let page = 0;
      let totalPages = 1;
      while (page < totalPages && page < ALL_MAX_PAGES) {
        const options = { page, size: ALL_PAGE_SIZE, includeDeleted, signal };
        const data = query
          ? await requestService.searchByParish(parishId, { ...options, query })
          : await requestService.getByParish(parishId, options);
        content.push(...(data?.content || []));
        totalPages = data?.totalPages ?? 1;
        page += 1;
      }
      return { content, truncated: totalPages > ALL_MAX_PAGES };
    },
    enabled: Boolean(parishId) && enabled,
    staleTime: 60_000,
    placeholderData: keepPreviousData,
  });
}

export function useParishUnpaidApproaching(parishId, page = 0, size = 10) {
  return useQuery({
    queryKey: parishDemandeKeys.unpaid(parishId, page, size),
    queryFn: ({ signal }) => requestService.getUnpaidApproaching(parishId, { page, size, signal }),
    enabled: Boolean(parishId),
    staleTime: 20_000,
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
