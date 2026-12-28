import React from 'react';
import { paymentModeLabel } from '../../constants/paymentModes';
import { formatCurrency } from '../../utils/formatCurrency';

/** Détail du prix. Sans le tarif de SasPay (carte, panne), aucun total définitif n’est annoncé. */
export default function PaymentFeeBreakdown({ quote }) {
  if (!quote) return null;
  const pending = quote.providerFeesPending;
  return (
    <div className="price-detail">
      <dl className="review">
        <div className="review-line">
          <dt>Offrande</dt>
          <dd>{formatCurrency(quote.montantFacture)}</dd>
        </div>
        <div className="review-line">
          <dt>{pending ? 'Frais de service' : 'Frais de paiement'}</dt>
          <dd>{formatCurrency(quote.montantFrais ?? 0)}</dd>
        </div>
        <div className="review-line review-total">
          <dt>{pending ? 'Total avant frais bancaires' : 'Total à payer'}</dt>
          <dd>{formatCurrency(quote.montantCharge)}</dd>
        </div>
      </dl>
      <p className="muted">
        {pending
          ? 'SasPay, notre partenaire de paiement, ajoute ses frais. Le total exact s’affiche chez eux avant que vous validiez.'
          : `Sur la page de paiement, choisissez bien ${paymentModeLabel(quote.mode).replace('-', '\u2011')} : les frais changent selon le réseau.`}
      </p>
    </div>
  );
}
