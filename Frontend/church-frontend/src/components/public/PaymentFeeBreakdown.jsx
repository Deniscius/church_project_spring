import React from 'react';
import { formatCurrency } from '../../utils/formatCurrency';

/** Détail du prix avant paiement. N’annonce un total que si les frais SasPay sont connus. */
export default function PaymentFeeBreakdown({ quote, loading }) {
  if (loading && !quote) {
    return <p className="muted" style={{ margin: 0 }}>Calcul du total…</p>;
  }
  if (!quote) return null;

  return (
    <div className="payment-fee-breakdown">
      <div className="info-list">
        <div className="info-row">
          <span>Prix de l’intention</span>
          <span>{formatCurrency(quote.montantFacture)}</span>
        </div>
        <div className="info-row">
          <span>
            Frais de service
            {quote.feePercentPlateforme != null ? ` (${quote.feePercentPlateforme}%)` : ''}
          </span>
          <span>{formatCurrency(quote.montantFraisPlateforme ?? 0)}</span>
        </div>
        <div className="info-row">
          <span>
            Frais de paiement
            {quote.feePercentAgregeateur != null ? ` (${quote.feePercentAgregeateur}%)` : ''}
          </span>
          <span>{quote.providerFeesPending ? 'Confirmés sur SasPay' : formatCurrency(quote.montantFraisAgregeateur ?? quote.montantFrais ?? 0)}</span>
        </div>
        <div className="info-row info-row-total payment-fee-total">
          <span>{quote.providerFeesPending ? 'Sous-total hors frais SasPay' : 'Total à payer'}</span>
          <strong>{formatCurrency(quote.montantCharge)}</strong>
        </div>
      </div>
      <p className="muted payment-fee-hint">
        {quote.providerFeesPending ? 'Les frais de paiement et le total définitif seront affichés sur SasPay avant votre validation.' : 'Ce total inclut les frais. C’est le montant qui sera débité.'}
      </p>
    </div>
  );
}
