import React from 'react';

export default function LoadError({ children, onRetry }) {
  return (
    <p className="alert-error" role="alert">
      {children}{' '}
      <button type="button" className="linkish" onClick={onRetry}>Réessayer</button>
    </p>
  );
}
