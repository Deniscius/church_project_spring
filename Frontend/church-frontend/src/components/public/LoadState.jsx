import React from 'react';
import AppButton from '../ui/AppButton';

/** Attente ou échec d’un chargement, avec de quoi réessayer. */
export default function LoadState({ loading, what = 'cette page', message = '', onRetry }) {
  if (loading) {
    return <p className="load-state muted" role="status">Chargement…</p>;
  }
  return (
    <div className="load-state" role="alert">
      <p>{message || `Impossible de charger ${what}. Vérifiez votre connexion.`}</p>
      {onRetry ? (
        <AppButton variant="secondary" onClick={() => onRetry()}>Réessayer</AppButton>
      ) : null}
    </div>
  );
}
