import React, { useMemo } from 'react';
import LoadState from './LoadState';
import { useTypePaiementsPublicQuery } from '../../hooks/queries/usePublicReferentiel';
import { isOnlineMode, paymentModeLabel, sortPaymentTypes } from '../../constants/paymentModes';
import { formatCurrency } from '../../utils/formatCurrency';

/** Choix du moyen de paiement en ligne, avec le total de chacun, frais compris. Les espèces se paient à la paroisse. */
export default function PaymentChoice({ value, fees = null, onChange, legend = 'Comment payer ?', disabled = false }) {
  const { data, isLoading, isError, refetch } = useTypePaiementsPublicQuery();
  const types = useMemo(
    () => sortPaymentTypes(data).filter((type) => isOnlineMode(type.mode)),
    [data]
  );

  if (isLoading || isError) {
    return <LoadState loading={isLoading} what="les moyens de paiement" onRetry={refetch} />;
  }
  if (!types.length) {
    return <p role="status">Le paiement en ligne n’est pas disponible pour le moment. Réessayez plus tard, ou adressez-vous au secrétariat de la paroisse.</p>;
  }

  return (
    <fieldset className="choice-list" disabled={disabled}>
      <legend className="step-subtitle">{legend}</legend>
      {types.map((type) => (
        <label key={type.publicId} className="choice">
          <input
            type="radio"
            name="moyen-paiement"
            checked={value === type.publicId}
            onChange={() => onChange(type)}
          />
          <span>{paymentModeLabel(type.mode, type.libelle)}</span>
          {fees?.[type.mode] ? (
            <span className="choice-price">
              {formatCurrency(fees[type.mode].montantCharge)}
              {fees[type.mode].providerFeesPending ? ' + frais' : ''}
            </span>
          ) : null}
        </label>
      ))}
    </fieldset>
  );
}
