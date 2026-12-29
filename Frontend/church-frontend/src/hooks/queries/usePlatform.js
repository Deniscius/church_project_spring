import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { deaneryService } from '../../services/deanery.service';
import { comptabiliteService, inscriptionService } from '../../services/inscription.service';
import { parishService } from '../../services/parish.service';
import { parishAccessService } from '../../services/parishAccess.service';
import { paymentTypeService } from '../../services/paymentType.service';
import { planSaasService } from '../../services/planSaas.service';
import { userService } from '../../services/user.service';

const list = (what, read) => (enabled = true) => ({
  queryKey: ['plateforme', what],
  queryFn: async () => (await read()) || [],
  enabled,
});
const queries = {
  parishes: list('paroisses', async () => ((await parishService.getAll()) || []).filter((parish) => !parish.isSystem)),
  deaneries: list('doyennes', async () => [...((await deaneryService.getAll()) || [])].sort((a, b) => (a.rang ?? 999) - (b.rang ?? 999))),
  registrations: list('inscriptions', inscriptionService.list),
  subscriptions: list('abonnements', comptabiliteService.listAbonnements),
  payouts: list('virements', comptabiliteService.listReversements),
  paymentsToCheck: list('paiements-a-verifier', comptabiliteService.listPaiementsAVerifier),
  offers: list('formules-proposees', planSaasService.listPublic),
  plans: list('formules', planSaasService.listAll),
  users: list('utilisateurs', userService.getAll),
  accesses: list('acces', parishAccessService.getAll),
  paymentTypes: list('moyens-paiement', paymentTypeService.getAll),
};

export const useParishes = (enabled) => useQuery(queries.parishes(enabled));
export const useDeaneries = (enabled) => useQuery(queries.deaneries(enabled));
export const useRegistrations = (enabled) => useQuery(queries.registrations(enabled));
export const useSubscriptions = (enabled) => useQuery(queries.subscriptions(enabled));
export const usePayouts = (enabled) => useQuery(queries.payouts(enabled));
/** Paiements en ligne que SasPay n’a pas confirmés comme prévu. */
export const usePaymentsToCheck = (enabled) => useQuery(queries.paymentsToCheck(enabled));
/** Formules que l’on peut proposer aujourd’hui à une paroisse. */
export const useSubscriptionOffers = (enabled) => useQuery(queries.offers(enabled));
/** Toutes les formules, y compris celles qui ne sont plus proposées. */
export const useSubscriptionPlans = () => useQuery(queries.plans());
export const usePlatformUsers = () => useQuery(queries.users());
export const useParishAccesses = (enabled) => useQuery(queries.accesses(enabled));
/** Paroisses où une personne a servi, la plus récente d’abord. */
export const useAffectations = (id, enabled = true) => useQuery({ ...list('parcours', () => userService.getAffectations(id))(enabled), queryKey: ['plateforme', 'parcours', id] });
export const usePaymentTypes = () => useQuery(queries.paymentTypes());

/**
 * Enregistre, puis relit les listes de la plateforme.
 * mutate(action, suite) : la suite s’exécute même si la relecture a retiré le formulaire de l’écran.
 */
export function usePlatformSave() {
  const queryClient = useQueryClient();
  const refresh = () => Promise.all([['plateforme'], ['paroisses'], ['equipe']].map((queryKey) => queryClient.invalidateQueries({ queryKey })));
  const mutation = useMutation({
    mutationFn: ({ action }) => action(),
    onSuccess: async (result, { next }) => { await refresh(); next?.(result); },
  });
  return { ...mutation, mutate: (action, next) => mutation.mutate({ action, next }) };
}
