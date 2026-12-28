import { useQuery } from '@tanstack/react-query';
import { paymentService } from '../../services/payment.service';

/** Prix total de chaque moyen de paiement, frais compris : { TMONEY: {…}, FLOOZ: {…}, CARTE: {…} }. */
export function usePaymentFees(montant) {
  const amount = Math.round(Number(montant) || 0);
  const { data } = useQuery({
    queryKey: ['paiements', 'frais', amount],
    queryFn: () => paymentService.feesForAmount(amount),
    enabled: amount > 0,
    staleTime: 10 * 60_000,
    select: (rows) => Object.fromEntries((rows || []).map((row) => [row.mode, row])),
  });
  return data || null;
}

/** Le total le plus bas connu, et s’il est le même partout. */
export function lowestTotal(fees) {
  const totals = Object.values(fees || {}).filter((fee) => !fee.providerFeesPending).map((fee) => fee.montantCharge);
  if (!totals.length) return null;
  return { amount: Math.min(...totals), same: totals.every((total) => total === totals[0]) };
}
