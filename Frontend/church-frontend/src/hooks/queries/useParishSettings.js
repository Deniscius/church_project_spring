import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { pricingService } from '../../services/pricing.service';
import { requestTypeService } from '../../services/requestType.service';
import { scheduleService } from '../../services/schedule.service';

const key = (parishId, what) => ['reglages', parishId, what];

export function useSchedules(parishId) {
  return useQuery({
    queryKey: key(parishId, 'horaires'),
    queryFn: async () => (await scheduleService.getByParish(parishId)) || [],
    enabled: Boolean(parishId),
  });
}

/** Les types de demande de la paroisse, chacun avec ses tarifs. */
export function useOffers(parishId) {
  return useQuery({
    queryKey: key(parishId, 'offres'),
    queryFn: async () => {
      const types = (await requestTypeService.getByParish(parishId)) || [];
      const tariffs = await Promise.all(types.map((type) => pricingService.getByTypeDemande(type.publicId)));
      return types.map((type, index) => ({ ...type, tariffs: (tariffs[index] || []).filter(Boolean) }));
    },
    enabled: Boolean(parishId),
  });
}

/**
 * Enregistre un réglage, puis relit tout ce qui en dépend : programme, site public, liturgie.
 * mutate(action, suite) : la suite s’exécute même si la relecture a retiré le formulaire de l’écran.
 */
export function useSettingSave(parishId) {
  const queryClient = useQueryClient();
  const refresh = () => Promise.all(
    [['reglages', parishId], ['horaires'], ['type-demandes'], ['forfait-tarifs'], ['liturgy', parishId]]
      .map((queryKey) => queryClient.invalidateQueries({ queryKey })),
  );
  const mutation = useMutation({
    mutationFn: ({ action }) => action(),
    onSuccess: async (result, { next }) => { await refresh(); next?.(result); },
    onError: refresh,
  });
  return { ...mutation, mutate: (action, next) => mutation.mutate({ action, next }) };
}
