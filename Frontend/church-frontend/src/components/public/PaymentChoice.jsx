import React, { useMemo } from 'react';
import LoadState from './LoadState';
import { useTypePaiementsPublicQuery } from '../../hooks/queries/usePublicReferentiel';
import { isOnlineMode, paymentModeLabel, sortPaymentTypes } from '../../constants/paymentModes';

/** Choix du moyen de paiement. onlineOnly : page de paiement, sans les espèces. */
export default function PaymentChoice({ value, onChange, onlineOnly = false, legend = 'Comment payer ?', disabled = false }) {
  const { data, isLoading, isError, refetch } = useTypePaiementsPublicQuery();
  const types = useMemo(
    () => sortPaymentTypes(data).filter((type) => !onlineOnly || isOnlineMode(type.mode)),
    [data, onlineOnly]
  );

  if (isLoading || isError) {
    return <LoadState loading={isLoading} what="les moyens de paiement" onRetry={refetch} />;
  }
  if (!types.length) {
    return <p role="status">Aucun paiement en ligne n’est disponible pour le moment. Vous pouvez payer au secrétariat.</p>;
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
        </label>
      ))}
    </fieldset>
  );
}
