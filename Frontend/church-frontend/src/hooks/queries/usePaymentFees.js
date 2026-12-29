import { useQueries, useQuery } from '@tanstack/react-query';
import { catalogueQuery } from '../../services/http/catalogue';
import { formatCurrency } from '../../utils/formatCurrency';

const toAmount = (montant) => Math.round(Number(montant) || 0);
const byMode = (rows) => Object.fromEntries((rows || []).map((row) => [row.mode, row]));
const feesQuery = (amount) => ({
  queryKey: ['paiements', 'frais', amount],
  queryFn: catalogueQuery(`/paiements/frais?montant=${amount}`),
  enabled: amount > 0,
  staleTime: 10 * 60_000,
  select: byMode,
});

/** Prix total de chaque moyen de paiement, frais compris : { TMONEY: {…}, FLOOZ: {…}, CARTE: {…} }. */
export function usePaymentFees(montant) {
  const { data } = useQuery(feesQuery(toAmount(montant)));
  return data || null;
}

/** Le total le plus bas connu, et s’il est le même partout. */
export function lowestTotal(fees) {
  const totals = Object.values(fees || {}).filter((fee) => !fee.providerFeesPending).map((fee) => fee.montantCharge);
  if (!totals.length) return null;
  return { amount: Math.min(...totals), same: totals.every((total) => total === totals[0]) };
}

/**
 * Affiche des prix avec les frais : « dès 2 193 F CFA ». Pendant le calcul, « … » : un prix
 * ne doit pas augmenter sous les yeux. Si un total reste inconnu, tous sont au tarif de la
 * paroisse et withFees est faux, pour ne pas mélanger les deux.
 */
export function usePricesWithFees(montants) {
  const amounts = [...new Set(montants.map(toAmount))].filter((amount) => amount > 0);
  const queries = useQueries({ queries: amounts.map(feesQuery) });
  const totals = new Map(amounts.map((amount, index) => [amount, lowestTotal(queries[index].data)]));
  const withFees = amounts.length > 0 && [...totals.values()].every(Boolean);
  const pending = queries.some((query) => query.isLoading);
  return {
    pending,
    withFees,
    format: (montant) => {
      if (pending) return '…';
      const total = withFees ? totals.get(toAmount(montant)) : null;
      return total ? `${total.same ? '' : 'dès '}${formatCurrency(total.amount)}` : formatCurrency(montant);
    },
  };
}
