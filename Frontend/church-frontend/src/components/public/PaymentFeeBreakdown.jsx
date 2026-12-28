import React from 'react';
import { formatCurrency } from '../../utils/formatCurrency';

/** Détail du prix. Aucun total définitif n’est annoncé tant que SasPay n’a pas donné ses frais. */
export default function PaymentFeeBreakdown({ quote }) {
  if (!quote) return null;
  const pending = quote.providerFeesPending;
  return (
    <>
      <dl className="review">
        <div className="review-line">
          <dt>Offrande</dt>
          <dd>{formatCurrency(quote.montantFacture)}</dd>
        </div>
        <div className="review-line">
          <dt>Frais de service</dt>
          <dd>{formatCurrency(quote.montantFraisPlateforme ?? 0)}</dd>
        </div>
        {pending ? null : (
          <div className="review-line">
            <dt>Frais de paiement</dt>
            <dd>{formatCurrency(quote.montantFraisAgregeateur ?? quote.montantFrais ?? 0)}</dd>
          </div>
        )}
        <div className="review-line review-total">
          <dt>{pending ? 'Total avant frais d’opérateur' : 'Total à payer'}</dt>
          <dd>{formatCurrency(quote.montantCharge)}</dd>
        </div>
      </dl>
      {pending ? (
        <p className="muted">
          SasPay, notre partenaire de paiement, ajoute les frais de votre opérateur. Le total
          exact s’affiche chez eux avant que vous validiez.
        </p>
      ) : null}
    </>
  );
}
